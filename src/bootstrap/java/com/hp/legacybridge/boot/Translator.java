package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;

/** 每个输入包有独立的类型空间。先登记继承关系，再生成方法转接，最后核对所有引用。 */
public final class Translator {
    private final Api api;
    private final Names names;
    private final IntegrationNames integrations;
    private final Set<String> errors;
    private final RuntimeScope scope;
    private final Calls calls;
    private final EntityCalls entities;
    private final EquipmentCalls equipment;
    private final LateStats stats=new LateStats();
    private final CriterionCalls criteria = new CriterionCalls();
    private final Extensions extensions;
    private final Map<String,String> locations = new TreeMap<>();
    private final Set<String> own = new HashSet<>();
    private int rewritten;

    void nested(NestedArchives context) {
        extensions.context = context;
        context.features = names.features;
    }

    public Translator(Api base, Set<String> errors) {
        this.api = new Api(base);
        for (var target : List.of(ENTITY,STACK,LookupCalls.BLOCK_ENTITY,LEVEL,MC + "world/level/chunk/LevelChunk",ITEM)) {
            var original = api.type(target);
            if (original == null) continue;
            var parents = new ArrayList<>(original.parents());
            parents.add(LIB + (target.equals(ITEM) ? "cap/ItemProvider" : "cap/Host"));
            api.add(target,new Api.Shape(original.flags(),parents,original.entries()));
        }
        String container = MC + "world/level/block/entity/BaseContainerBlockEntity";
        if (api.type(container) != null) {
            var baseContainer = api.type(container);
            var parents = new ArrayList<>(baseContainer.parents());
            parents.add(LIB + "cap/ContainerProvider");
            api.add(container,new Api.Shape(baseContainer.flags(),parents,baseContainer.entries()));
        }
        this.names = new Names(api);
        this.scope = new RuntimeScope(api,errors);
        this.integrations = new IntegrationNames(names);
        this.errors = errors;
        this.calls = new Calls(api, errors);
        this.entities = new EntityCalls(api,names);
        this.equipment = new EquipmentCalls(api,names);
        this.extensions = new Extensions(api, names, errors);
    }
    public void inspect(Archive.Input input, java.util.zip.ZipFile zip) throws java.io.IOException {
        if (input.ids().size()==1) stats.modId=input.ids().getFirst();
        extensions.read(input, zip);
    }
    Map<String,byte[]> resources() { return extensions.overlay; }
    Set<String> hidden() { return extensions.hidden; }
    Set<String> features() { return Set.copyOf(names.features); }
    public int rewritten() { return rewritten; }
    public Map<String,String> locations() { return Collections.unmodifiableMap(locations); }
    public void declare(String path, byte[] source) {
        var reader = new ClassReader(source);
        String name = reader.getClassName();
        if (!path.equals(name + ".class") || !own.add(name)) {
            errors.add("Mismatched or repeated class " + path);
            return;
        }
        integrations.begin(source);
        var declaration = Api.describe(reader, true, integrations, errors);
        api.add(name, declaration);
        entities.inspect(reader,declaration);
        stats.scan(reader,declaration);
        criteria.scan(reader, declaration);
    }
    public byte[] translate(byte[] source) {
        scope.prepare(own);
        var input = new ClassReader(source);
        ClassNode raw = new ClassNode();
        input.accept(raw, ClassReader.EXPAND_FRAMES);
        if (raw.visibleAnnotations != null && raw.visibleAnnotations.removeIf(n -> n.desc.equals("L" + FG + "eventbus/api/Cancelable;"))) {
            raw.interfaces.add(NEO + "bus/api/ICancellableEvent");
        }
        ClassNode node = new ClassNode();
        if (!names.features.contains("Icons")) {
            for (var method : raw.methods) for (var item : method.instructions)
                if (item instanceof LdcInsnNode constant && constant.cst instanceof String text
                        && text.endsWith("textures/gui/icons.png")) names.features.add("Icons");
        }
        integrations.begin(source);
        raw.accept(new ClassRemapper(node, integrations));
        equipment.parent(node);
        RecipeCalls.adapt(node,names);
        WidgetCalls.prepare(node,api,names,extensions);
        if (node.interfaces.remove(RenderCalls.CONSUMER)) node.interfaces.add(RenderCalls.LEGACY);
        node.innerClasses.removeIf(inner -> inner.outerName != null && tracked(inner.outerName)
                && (!inner.name.startsWith(inner.outerName + "$") || api.type(inner.outerName) == null));
        if (node.visibleAnnotations != null) for (var a : node.visibleAnnotations) {
            if (a.desc.equals("L" + EVENT_SUB + ";") && a.values != null) {
                for (int i = 0; i < a.values.size(); i += 2) {
                    if (a.values.get(i).equals("bus") && a.values.get(i + 1) instanceof String[] val && val[1].equals("FORGE"))
                        val[1] = "GAME";
                }
            }
        }
        if (api.inherits(node.name,MC + "world/level/block/entity/BaseContainerBlockEntity")) names.features.add("Caps");
        boolean injection = InjectionPoints.present(node);
        if (injection) new InjectionPoints(api, names, errors, node, extensions.refmaps.getOrDefault(node.name, Map.of())).apply(node);
        var generated = new ArrayList<MethodNode>();
        var codecs = new CodecCalls(api);
        integrations.adapt(api, node, generated, errors);
        var criterionSubscriber = integrations.criteria ? criteria.adapt(api, node, stats.modId) : null;
        for (int i = 0; i < node.methods.size(); i++) {
            var old = raw.methods.get(i);
            var body = node.methods.get(i);
            if (body.name.equals("invalidateCaps") || body.name.equals("reviveCaps")) names.features.add("Caps");
            for (var insn : body.instructions) if (insn instanceof MethodInsnNode method
                    && (method.name.equals("invalidateCaps") || method.name.equals("reviveCaps")
                        || method.name.equals("deserializeCaps") || method.name.equals("serializeCaps"))) names.features.add("Caps");
            if (body.name.equals("createUnSidedHandler") && body.desc.equals("()L" + NF + "items/IItemHandler;")
                    && api.inherits(node.name,LIB + "cap/ContainerProvider"))
                body.access = (body.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
            equipment.patch(body);
            LootCalls.patch(api,names,body);
            calls.patch(body);
            entities.patch(body,errors);
            codecs.adapt(node,body,generated);
            calls.splitTick(node, body, generated);
            boolean forwarded = LootCalls.forward(api,names,node,body,generated) || EffectCalls.forward(api,node,body,generated) || equipment.forward(node,body,generated) || entities.forward(node,body,generated) || codecs.forward(node,body,generated) || calls.forward(node, body, generated);
            if (old.name.startsWith("m_") && !forwarded && !injection) {
                if (body.name.equals(old.name)) errors.add("Unknown override " + old.name + old.desc);
                // 旧索引只包含公开或受保护的父方法，包内辅助方法不能覆盖这些父方法。
                else if (api.oldDeclaration(old.name, old.desc) != null && (old.access & ACC_STATIC)==0
                        && (old.access & (ACC_PUBLIC|ACC_PROTECTED))!=0
                        && api.link(node.superName, body.name, body.desc) == null
                        && node.interfaces.stream().noneMatch(p -> api.link(p, body.name, body.desc) != null))
                {
                    String problem = "Changed override " + node.name + "." + body.name + body.desc;
                    scope.problems(node.name).add(problem);
                    locations.putIfAbsent(problem,node.name + " extends " + node.superName);
                }
            }
        }
        for (var method : generated) {
            if (node.methods.stream().anyMatch(m -> m.name.equals(method.name) && m.desc.equals(method.desc)))
                errors.add("Conflicting generated method " + node.name + "." + method.name);
            else node.methods.add(method);
        }
        if (stats.migrate(node)) names.features.add("Statistics");
        scope.visit(node);
        // Kotlin 原生加载器会识别单例并注册实例订阅，不能套用静态类的拆分规则。
        var companion = extensions.kotlinLoader ? null : SubscriberClasses.split(node);
        addSubscriber(criterionSubscriber);
        addSubscriber(companion);
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        byte[] code = writer.toByteArray();
        api.addClass(code, true);
        rewritten++;
        return code;
    }
    private void addSubscriber(ClassNode companion) {
        if (companion != null) {
            var auxiliary = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            companion.accept(auxiliary);
            var target = auxiliary.toByteArray();
            if (!own.add(companion.name) || extensions.overlay.putIfAbsent(companion.name + ".class",target) != null)
                errors.add("Duplicate subscriber " + companion.name);
            api.addClass(target,true);
            check(target);
        }
    }
    public void finish() { scope.finish(locations); }
    public void check(byte[] code) {
        new Links(api, scope.problems(new ClassReader(code).getClassName()), locations).verify(code);
    }
}
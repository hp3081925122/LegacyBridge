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
    private final Calls calls;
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
        this.names = new Names(api);
        this.integrations = new IntegrationNames(names);
        this.errors = errors;
        this.calls = new Calls(api, errors);
        this.extensions = new Extensions(api, names, errors);
    }
    public void inspect(Archive.Input input, java.util.zip.ZipFile zip) throws java.io.IOException {
        extensions.read(input, zip);
    }
    Map<String,byte[]> resources() { return extensions.overlay; }
    Set<String> hidden() { return extensions.hidden; }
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
        api.add(name, Api.describe(reader, true, integrations, errors));
    }
    public byte[] translate(byte[] source) {
        var input = new ClassReader(source);
        ClassNode raw = new ClassNode();
        input.accept(raw, ClassReader.EXPAND_FRAMES);
        if (raw.visibleAnnotations != null && raw.visibleAnnotations.removeIf(n -> n.desc.equals("L" + FG + "eventbus/api/Cancelable;"))) {
            raw.interfaces.add(NEO + "bus/api/ICancellableEvent");
        }
        ClassNode node = new ClassNode();
        integrations.begin(source);
        raw.accept(new ClassRemapper(node, integrations));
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
        boolean injection = InjectionPoints.present(node);
        if (injection) new InjectionPoints(api, names, errors, node, extensions.refmaps.getOrDefault(node.name, Map.of())).apply(node);
        var generated = new ArrayList<MethodNode>();
        integrations.adapt(api, node, generated, errors);
        for (int i = 0; i < node.methods.size(); i++) {
            var old = raw.methods.get(i);
            var body = node.methods.get(i);
            calls.patch(body);
            calls.splitTick(node, body, generated);
            boolean forwarded = calls.forward(node, body, generated);
            if (old.name.startsWith("m_") && !forwarded && !injection) {
                if (body.name.equals(old.name)) errors.add("Unknown override " + old.name + old.desc);
                else if (api.oldDeclaration(old.name, old.desc) != null && (old.access & (ACC_STATIC | ACC_PRIVATE)) == 0
                        && api.link(node.superName, body.name, body.desc) == null
                        && node.interfaces.stream().noneMatch(p -> api.link(p, body.name, body.desc) != null))
                    errors.add("Changed override " + api.oldDeclaration(old.name, old.desc) + "." + body.name + body.desc);
            }
        }
        for (var method : generated) {
            if (node.methods.stream().anyMatch(m -> m.name.equals(method.name) && m.desc.equals(method.desc)))
                errors.add("Conflicting generated method " + node.name + "." + method.name);
            else node.methods.add(method);
        }
        var companion = SubscriberClasses.split(node);
        if (companion != null) {
            var auxiliary = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            companion.accept(auxiliary);
            var target = auxiliary.toByteArray();
            if (!own.add(companion.name) || extensions.overlay.putIfAbsent(companion.name + ".class",target) != null)
                errors.add("Duplicate subscriber " + companion.name);
            api.addClass(target,true);
            check(target);
        }
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        byte[] code = writer.toByteArray();
        api.addClass(code, true);
        rewritten++;
        return code;
    }
    public void check(byte[] code) {
        new Links(api, errors, locations).verify(code);
    }
}
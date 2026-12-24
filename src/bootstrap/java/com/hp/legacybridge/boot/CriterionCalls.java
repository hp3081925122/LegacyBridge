package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static org.objectweb.asm.Opcodes.*;

/** 只提前公共初始化阶段无条件登记的静态触发器，不能提前执行整个初始化方法。 */
final class CriterionCalls {
    private static final String SETUP = "fml/event/lifecycle/FMLCommonSetupEvent";
    private static final String EVENT = NF + "registries/RegisterEvent";
    private static final String BASE = LIB + "LegacyCriteria";
    private static final String TRIGGER = BASE + "$Trigger";
    private static final String CRITERION = "L" + MC + "advancements/CriterionTrigger;";
    private static final String REGISTER = "(" + CRITERION + ")" + CRITERION;
    private final Set<String> entries = new HashSet<>();

    private static boolean linear(MethodNode method) {
        if (!method.tryCatchBlocks.isEmpty()) return false;
        for (var op : method.instructions)
            if (op instanceof JumpInsnNode || op instanceof LookupSwitchInsnNode || op instanceof TableSwitchInsnNode)
                return false;
        return true;
    }

    void scan(ClassReader reader, Api.Shape shape) {
        if (shape.entries().keySet().stream().noneMatch(s -> s.contains("/FMLCommonSetupEvent;"))) return;
        Map<String, Set<String>> forwarded = new HashMap<>();
        reader.accept(new ClassVisitor(ASM9) {
            @Override public MethodVisitor visitMethod(int flags, String name, String desc, String signature, String[] exceptions) {
                boolean setup = desc.equals("(L" + FG + SETUP + ";)V");
                if (!setup && !desc.equals("()V")) return null;
                return new MethodNode(ASM9, flags, name, desc, signature, exceptions) {
                    @Override public void visitEnd() {
                        if (!linear(this)) return;
                        String key = reader.getClassName() + "." + name;
                        if (setup) entries.add(key);
                        Set<String> targets = setup ? entries : forwarded.computeIfAbsent(key, unused -> new HashSet<>());
                        for (var op : instructions) {
                            if (op instanceof MethodInsnNode call && call.getOpcode() == INVOKESTATIC && call.desc.equals("()V"))
                                targets.add(call.owner + "." + call.name);
                            if (setup && op instanceof InvokeDynamicInsnNode lambda && lambda.desc.endsWith(")Ljava/lang/Runnable;")
                                    && lambda.bsmArgs.length > 1 && lambda.bsmArgs[1] instanceof Handle ref
                                    && ref.getDesc().equals("()V") && ref.getOwner().equals(reader.getClassName())
                                    && lambda.getNext() instanceof MethodInsnNode next && next.name.equals("enqueueWork")
                                    && next.owner.equals(FG + SETUP))
                                entries.add(ref.getOwner() + "." + ref.getName());
                        }
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        // 只展开本类中已确定由 enqueueWork 调用的一级转发，不沿任意方法链推断。
        var targets = new HashSet<String>();
        forwarded.forEach((key, calls) -> { if (entries.contains(key)) targets.addAll(calls); });
        entries.addAll(targets);
    }

    private static AbstractInsnNode step(AbstractInsnNode start, boolean back) {
        do { start = back ? start.getPrevious() : start.getNext(); }
        while (start != null && start.getOpcode() < 0);
        return start;
    }

    ClassNode adapt(Api api, ClassNode node, String modId) {
        Map<String, FieldInsnNode> fields = new LinkedHashMap<>();
        for (var method : node.methods) {
            boolean setup = modId != null && (method.desc.equals("(L" + NEO + SETUP + ";)V") || method.desc.equals("()V"))
                    && entries.contains(node.name + "." + method.name) && linear(method);
            for (var op : method.instructions) {
                PredicateCalls.patch(op);
                if (!(op instanceof MethodInsnNode call)) continue;
                if (call.getOpcode() == INVOKEVIRTUAL && call.owner.equals(MC + "advancements/critereon/ContextAwarePredicate")
                        && call.name.equals("toJson") && call.desc.equals("(L" + BASE + "$WriteContext;)Lcom/google/gson/JsonElement;")) {
                    call.desc = Calls.withReceiver(call.owner, call.desc);
                    call.owner = BASE + "$WriteContext";
                    call.setOpcode(INVOKESTATIC);
                    continue;
                }
                if (call.getOpcode() != INVOKESTATIC) continue;
                if (call.owner.equals(MC + "advancements/critereon/EntityPredicate") && call.name.equals("fromJson")
                        && call.desc.equals("(Lcom/google/gson/JsonObject;Ljava/lang/String;L" + BASE + "$ReadContext;)L"
                                + MC + "advancements/critereon/ContextAwarePredicate;")) call.owner = BASE + "$ReadContext";
                if (!setup || !call.owner.equals(MC + "advancements/CriteriaTriggers") || !call.name.equals("register")
                        || !call.desc.equals(REGISTER) || !(step(call, true) instanceof FieldInsnNode field)
                        || field.getOpcode() != GETSTATIC || step(call, false) == null || step(call, false).getOpcode() != POP) continue;
                String type = Type.getType(field.desc).getInternalName();
                var owner = api.type(field.owner);
                var link = api.link(field.owner, field.name, field.desc);
                if (owner == null || (owner.flags() & ACC_PUBLIC) == 0 || link == null
                        || (link.flags() & (ACC_PUBLIC | ACC_STATIC)) != (ACC_PUBLIC | ACC_STATIC)
                        || !api.inherits(type, TRIGGER)) continue;
                fields.putIfAbsent(field.owner + "." + field.name, field);
                call.owner = BASE;
                call.name = "registered";
            }
        }
        if (fields.isEmpty()) return null;
        ClassNode out = new ClassNode();
        out.visit(node.version, ACC_PUBLIC | ACC_FINAL | ACC_SUPER, node.name + "$LegacyBridgeCriteria", null, "java/lang/Object", null);
        var sub = out.visitAnnotation("L" + EVENT_SUB + ";", true);
        sub.visit("modid", modId);
        sub.visitEnum("bus", "L" + EVENT_SUB + "$Bus;", "MOD");
        sub.visitEnd();
        var method = out.visitMethod(ACC_PUBLIC | ACC_STATIC, "registerCriteria", "(L" + EVENT + ";)V", null, null);
        method.visitAnnotation("L" + SUBSCRIBE + ";", true).visitEnd();
        var end = new Label();
        method.visitVarInsn(ALOAD, 0);
        method.visitMethodInsn(INVOKEVIRTUAL, EVENT, "getRegistryKey", "()L" + KEY + ";", false);
        method.visitFieldInsn(GETSTATIC, KEYS, "TRIGGER_TYPE", "L" + KEY + ";");
        method.visitJumpInsn(IF_ACMPNE, end);
        for (var field : fields.values()) {
            method.visitVarInsn(ALOAD, 0);
            method.visitFieldInsn(GETSTATIC, field.owner, field.name, field.desc);
            method.visitMethodInsn(INVOKESTATIC, BASE, "publish", "(L" + EVENT + ";L" + TRIGGER + ";)V", false);
        }
        method.visitLabel(end);
        method.visitFrame(F_SAME, 0, null, 0, null);
        method.visitInsn(RETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        return out;
    }
}

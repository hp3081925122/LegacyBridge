package com.hp.legacybridge.boot;

import java.util.Collection;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static org.objectweb.asm.Opcodes.*;

/** 旧结构、放置规则和条件的编解码器。只在目标声明确实变化时调整返回值。 */
final class CodecCalls {
    private static final String CODEC = "Lcom/mojang/serialization/Codec;";
    private static final String MAP = "Lcom/mojang/serialization/MapCodec;";
    private static final String CONVERT = LIB + "MigrationApi";
    private final Api api;
    CodecCalls(Api api) { this.api = api; }

    private boolean changed(String owner, String name, String desc) {
        return desc.endsWith(CODEC) && tracked(owner) && api.link(owner,name,desc) == null
                && api.link(owner,name,replaced(desc)) != null;
    }
    private static String replaced(String desc) { return desc.substring(0,desc.length()-CODEC.length()) + MAP; }
    private static MethodInsnNode convert() { return Calls.direct(CONVERT,"mapCodec","(" + CODEC + ")" + MAP); }
    private static MethodInsnNode unwrap() {
        return new MethodInsnNode(INVOKEVIRTUAL,"com/mojang/serialization/MapCodec","codec","()" + CODEC,false);
    }
    void adapt(ClassNode type, MethodNode body, Collection<MethodNode> generated) {
        for (var insn : body.instructions.toArray()) {
            if (insn instanceof InvokeDynamicInsnNode indy) lambda(type,indy,generated);
            else if (insn instanceof MethodInsnNode call && changed(call.owner,call.name,call.desc)) {
                call.desc = replaced(call.desc);
                body.instructions.insert(call,unwrap());
            } else if (insn instanceof FieldInsnNode field && (field.getOpcode() == GETSTATIC || field.getOpcode() == GETFIELD)
                    && changed(field.owner,field.name,field.desc)) {
                field.desc = MAP;
                body.instructions.insert(field,unwrap());
            }
        }
    }

    // 在原调用者内部生成静态适配方法，保留捕获的实参、调用时机以及私有目标的可访问性。
    private void lambda(ClassNode type, InvokeDynamicInsnNode indy, Collection<MethodNode> generated) {
        if (!indy.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory") || indy.bsmArgs.length < 3
                || !(indy.bsmArgs[0] instanceof Type sam) || !(indy.bsmArgs[1] instanceof Handle impl)
                || !(indy.bsmArgs[2] instanceof Type actual) || !actual.getDescriptor().endsWith(CODEC)
                || !impl.getDesc().endsWith(CODEC)) return;
        Type result = Type.getReturnType(indy.desc);
        if (result.getSort() != Type.OBJECT || !changed(result.getInternalName(),indy.name,sam.getDescriptor())) return;
        int opcode = switch (impl.getTag()) {
            case H_INVOKESTATIC -> INVOKESTATIC;
            case H_INVOKEVIRTUAL -> INVOKEVIRTUAL;
            case H_INVOKEINTERFACE -> INVOKEINTERFACE;
            case H_INVOKESPECIAL -> INVOKESPECIAL;
            default -> 0;
        };
        if (opcode == 0) return;
        String desc = opcode == INVOKESTATIC ? impl.getDesc() : Calls.withReceiver(impl.getOwner(),impl.getDesc());
        boolean itf = (type.access & ACC_INTERFACE) != 0;
        var fn = new MethodNode((itf ? ACC_PUBLIC : ACC_PRIVATE) | ACC_STATIC | ACC_SYNTHETIC,
                "legacybridge$codec$" + generated.size(),replaced(desc),null,null);
        int slot = 0;
        for (var arg : Type.getArgumentTypes(desc)) {
            fn.instructions.add(new VarInsnNode(arg.getOpcode(ILOAD),slot));
            slot += arg.getSize();
        }
        boolean map = changed(impl.getOwner(),impl.getName(),impl.getDesc());
        fn.instructions.add(new MethodInsnNode(opcode,impl.getOwner(),impl.getName(),
                map ? replaced(impl.getDesc()) : impl.getDesc(),impl.isInterface()));
        if (!map) fn.instructions.add(convert());
        fn.instructions.add(new InsnNode(ARETURN));
        generated.add(fn);
        indy.bsmArgs[0] = Type.getMethodType(replaced(sam.getDescriptor()));
        indy.bsmArgs[1] = new Handle(H_INVOKESTATIC,type.name,fn.name,fn.desc,itf);
        indy.bsmArgs[2] = Type.getMethodType(replaced(actual.getDescriptor()));
    }

    boolean forward(ClassNode type, MethodNode old, Collection<MethodNode> generated) {
        if (!old.desc.endsWith(CODEC) || (old.access & (ACC_STATIC | ACC_PRIVATE)) != 0) return false;
        String desc = replaced(old.desc);
        if (type.methods.stream().anyMatch(n -> old.name.equals(n.name) && desc.equals(n.desc))) return false;
        if ((type.superName == null || !changed(type.superName,old.name,old.desc))
                && type.interfaces.stream().noneMatch(id -> changed(id,old.name,old.desc))) return false;
        var fn = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE,old.name,desc,null,null);
        fn.instructions.add(new VarInsnNode(ALOAD,0));
        int index = 1;
        for (Type arg : Type.getArgumentTypes(desc)) {
            fn.instructions.add(new VarInsnNode(arg.getOpcode(ILOAD),index));
            index += arg.getSize();
        }
        boolean itf = (type.access & ACC_INTERFACE) != 0;
        fn.instructions.add(new MethodInsnNode(itf ? INVOKEINTERFACE : INVOKEVIRTUAL,type.name,old.name,old.desc,itf));
        fn.instructions.add(convert());
        fn.instructions.add(new InsnNode(ARETURN));
        generated.add(fn);
        return true;
    }
}
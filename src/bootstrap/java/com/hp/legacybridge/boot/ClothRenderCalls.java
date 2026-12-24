package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.RenderCalls.BUFFER;
import static com.hp.legacybridge.boot.RenderCalls.V;
import static org.objectweb.asm.Opcodes.*;

/** Cloth 的列表保留原生缓冲区签名。子类回调和对父类的调用在这条边界转换。 */
final class ClothRenderCalls {
    private static final String LEGACY = "L" + BUFFER + ";";
    private static final String NATIVE = "L" + V + "BufferBuilder;";
    private static final String TESS = "L" + V + "Tesselator;";
    private static final String LIST = "me/shedaniel/clothconfig2/gui/";
    private ClothRenderCalls() {}

    private static String nativeMethod(Api api, String owner, String name, String desc) {
        if (!name.equals("renderBackBackground") && !name.equals("renderScrollBar") && !name.equals("fillGradient")) return null;
        if (!desc.contains(LEGACY) || api.link(owner, name, desc) != null) return null;
        String nativeDesc = desc.replace(LEGACY, NATIVE);
        var link = api.link(owner, name, nativeDesc);
        return link != null && link.owner().startsWith(LIST) ? nativeDesc : null;
    }

    static void patch(Api api, ClassNode node, List<MethodNode> generated) {
        for (var method : node.methods) {
            if ((method.access & (ACC_STATIC | ACC_PRIVATE)) == 0) {
                String desc = nativeMethod(api, node.superName, method.name, method.desc);
                if (desc != null && desc.contains(TESS) &&
                        node.methods.stream().noneMatch(m -> m.name.equals(method.name) && m.desc.equals(desc)))
                    generated.add(override(node.name, method, desc));
            }
            for (var insn : method.instructions.toArray()) {
                if (!(insn instanceof MethodInsnNode call)) continue;
                String desc = nativeMethod(api, call.owner, call.name, call.desc);
                if (desc == null) continue;
                Type[] args = Type.getArgumentTypes(call.desc);
                int index = 0;
                while (!args[index].getDescriptor().equals(LEGACY)) index++;
                int[] slots = new int[args.length];
                var list = new InsnList();
                // 渐变参数含双精度坐标，按真实栈宽暂存，转换后再恢复。
                for (int i = args.length - 1; i > index; --i) {
                    slots[i] = method.maxLocals;
                    method.maxLocals += args[i].getSize();
                    list.add(new VarInsnNode(args[i].getOpcode(ISTORE), slots[i]));
                }
                list.add(new MethodInsnNode(INVOKEVIRTUAL, BUFFER, "clothBatch", "()" + NATIVE, false));
                for (int i = index + 1; i < args.length; ++i)
                    list.add(new VarInsnNode(args[i].getOpcode(ILOAD), slots[i]));
                method.instructions.insertBefore(call, list);
                call.desc = desc;
            }
        }
    }

    private static MethodNode override(String owner, MethodNode legacy, String desc) {
        var bridge = new MethodNode(ACC_PUBLIC | ACC_BRIDGE | ACC_SYNTHETIC, legacy.name, desc, null, null);
        var args = Type.getArgumentTypes(desc);
        int buffer = 0, tess = 0, slot = 1;
        for (var arg : args) {
            if (arg.getDescriptor().equals(NATIVE)) buffer = slot;
            if (arg.getDescriptor().equals(TESS)) tess = slot;
            slot += arg.getSize();
        }
        Label start = new Label(), end = new Label(), failure = new Label();
        bridge.visitTryCatchBlock(start, end, failure, null);
        builder(bridge, tess);
        bridge.visitVarInsn(ALOAD, buffer);
        bridge.visitMethodInsn(INVOKEVIRTUAL, BUFFER, "enterCloth", "(" + NATIVE + ")V", false);
        bridge.visitLabel(start);
        bridge.visitVarInsn(ALOAD, 0);
        slot = 1;
        for (var arg : args) {
            if (slot == buffer) builder(bridge, tess);
            else bridge.visitVarInsn(arg.getOpcode(ILOAD), slot);
            slot += arg.getSize();
        }
        bridge.visitMethodInsn(INVOKEVIRTUAL, owner, legacy.name, legacy.desc, false);
        bridge.visitLabel(end);
        builder(bridge, tess);
        bridge.visitMethodInsn(INVOKEVIRTUAL, BUFFER, "exitCloth", "()V", false);
        bridge.visitInsn(RETURN);
        bridge.visitLabel(failure);
        bridge.visitFrame(F_SAME1, 0, null, 1, new Object[]{"java/lang/Throwable"});
        builder(bridge, tess);
        bridge.visitMethodInsn(INVOKEVIRTUAL, BUFFER, "exitCloth", "()V", false);
        bridge.visitInsn(ATHROW);
        return bridge;
    }

    private static void builder(MethodNode bridge, int tess) {
        bridge.visitVarInsn(ALOAD, tess);
        bridge.visitMethodInsn(INVOKESTATIC, BUFFER, "getBuilder", "(" + TESS + ")" + LEGACY, false);
    }
}

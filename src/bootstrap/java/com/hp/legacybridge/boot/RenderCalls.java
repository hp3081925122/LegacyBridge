package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;

/** 处理两代顶点流水线。变更方法签名时同时转接调用点与供游戏调用的覆写。 */
final class RenderCalls {
    static final String V = "com/mojang/blaze3d/vertex/";
    static final String CONSUMER = V + "VertexConsumer";
    static final String LEGACY = LIB + "ui/LegacyVertex";
    static final String HELPER = LIB + "ui/Vertices";
    static final String BUFFER = LIB + "ui/LegacyBuffer";
    static final String MODELS = MC + "client/model/";
    static final String OLD = "(L" + V + "PoseStack;L" + CONSUMER + ";IIFFFF)V";
    static final String NEW = OLD.replace("FFFF", "I");
    static final String RENDERER = MC + "client/renderer/";
    static final String RENDER_SYSTEM = "com/mojang/blaze3d/systems/RenderSystem";
    private final Api api;
    RenderCalls(Api api) { this.api = api; }
    boolean field(FieldInsnNode f) {
        if (!f.owner.equals(V + "DefaultVertexFormat") || f.getOpcode() != GETSTATIC) return false;
        if (f.name.startsWith("ELEMENT_") && api.link(V + "VertexFormatElement",f.name.substring(8),f.desc) != null) {
            f.owner = V + "VertexFormatElement";
            f.name = f.name.substring(8);
            return true;
        }
        if (f.name.equals("POSITION_COLOR_TEX")) {
            f.owner = HELPER;
            return true;
        }
        return false;
    }
    private boolean invoke(MethodInsnNode call, String helper, String receiver) {
        String desc = call.getOpcode() == INVOKESTATIC ? call.desc : withReceiver(receiver,call.desc);
        var target = api.link(helper,call.name,desc);
        if (target == null || !target.isStatic()) return false;
        redirect(call,helper,call.name,desc);
        return true;
    }
    boolean method(MethodInsnNode m) {
        if (m.owner.equals(CONSUMER) || m.owner.equals(BUFFER) || m.owner.equals(LEGACY)
                || (m.desc.endsWith("L" + CONSUMER + ";") || m.name.equals("endVertex")) && api.inherits(m.owner,CONSUMER)) {
            if (m.getOpcode() != INVOKESPECIAL && invoke(m,HELPER,CONSUMER)) return true;
        }
        if (m.owner.equals(V + "Tesselator") || m.owner.equals(V + "VertexBuffer")
                || m.owner.equals(V + "BufferUploader") || m.owner.equals(RENDERER + "MultiBufferSource"))
            return invoke(m,BUFFER,m.owner);
        if (m.owner.equals(RENDER_SYSTEM) || m.owner.equals(MC + "client/Minecraft")
                || m.owner.equals(V + "PoseStack") || m.owner.equals(RENDERER + "entity/ItemRenderer"))
            return invoke(m,HELPER,m.owner);
        return false;
    }
    void patch(MethodNode body,MethodInsnNode m) {
        if (!m.desc.equals(OLD)) return;
        if (!(m.name.equals("renderToBuffer") || m.name.equals("render"))) return;
        if (api.link(m.owner,m.name,OLD) != null || api.link(m.owner,m.name,NEW) == null) return;
        body.instructions.insertBefore(m,direct(HELPER,"pack","(FFFF)I"));
        m.desc = NEW;
    }
    boolean forward(ClassNode type,MethodNode old,Collection<MethodNode> methods) {
        if (!old.name.equals("renderToBuffer") || !old.desc.equals(OLD)) return false;
        if (!api.inherits(type.name,MODELS + "Model")) return false;
        var bridge = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE,old.name,NEW,null,null);
        var list = bridge.instructions;
        for (int i=0;i<3;i++) list.add(new VarInsnNode(ALOAD,i));
        list.add(new VarInsnNode(ILOAD,3));
        list.add(new VarInsnNode(ILOAD,4));
        for (var channel : List.of("red","green","blue","alpha")) {
            list.add(new VarInsnNode(ILOAD,5));
            list.add(direct(HELPER,channel,"(I)F"));
        }
        list.add(new MethodInsnNode(INVOKEVIRTUAL,type.name,old.name,old.desc,false));
        list.add(new InsnNode(RETURN));
        methods.add(bridge);
        return true;
    }
}
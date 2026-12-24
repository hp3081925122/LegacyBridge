package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static org.objectweb.asm.Opcodes.*;

/** Forge 的静态注册遍历与实例注册遍历互相独立。NeoForge 对混用直接报错，因此将静态入口分离。 */
final class SubscriberClasses {
    private SubscriberClasses() {}
    static AnnotationNode annotation(List<AnnotationNode> all, String type) {
        if (all != null) for (var a : all) if (a.desc.equals("L" + type + ";")) return a;
        return null;
    }
    static ClassNode split(ClassNode source) {
        var auto = annotation(source.visibleAnnotations, EVENT_SUB);
        var mod = annotation(source.visibleAnnotations, NEO + "fml/common/Mod");
        boolean instance = false;
        var statics = new ArrayList<MethodNode>();
        for (var method : source.methods) {
            if (annotation(method.visibleAnnotations, SUBSCRIBE) == null) continue;
            if ((method.access & ACC_STATIC) == 0) instance = true;
            else statics.add(method);
        }
        if (statics.isEmpty()) {
            // 主类的实例由加载器构造。它没有自动注册的静态方法，手动注册仍然保留。
            if (auto != null && (mod != null || source.methods.stream().noneMatch(m -> m.name.equals("<clinit>"))))
                source.visibleAnnotations.remove(auto);
            return null;
        }
        if (!instance) return null;
        var out = new ClassNode();
        out.visit(source.version, ACC_PUBLIC | ACC_FINAL | ACC_SUPER, source.name + "$LegacyBridgeStaticEvents", null, "java/lang/Object", null);
        if (auto != null) {
            source.visibleAnnotations.remove(auto);
            if (mod != null && mod.values != null) {
                if (auto.values == null) auto.values = new ArrayList<>();
                int id = auto.values.indexOf("modid");
                if (id < 0) auto.visit("modid",mod.values.get(mod.values.indexOf("value")+1));
            }
            out.visibleAnnotations = new ArrayList<>(List.of(auto));
        }
        // 通过本类静态方法保持原订阅类的初始化时机。
        var trigger = new MethodNode(ACC_PUBLIC | ACC_STATIC | ACC_SYNTHETIC,"legacybridge$initializeSubscriber","()V",null,null);
        trigger.instructions.add(new InsnNode(RETURN));
        source.methods.add(trigger);
        var init = new MethodNode(ACC_STATIC,"<clinit>","()V",null,null);
        init.instructions.add(new MethodInsnNode(INVOKESTATIC,source.name,trigger.name,trigger.desc,(source.access & ACC_INTERFACE) != 0));
        init.instructions.add(new InsnNode(RETURN));
        out.methods.add(init);
        for (var original : statics) {
            var annotation = annotation(original.visibleAnnotations,SUBSCRIBE);
            original.visibleAnnotations.remove(annotation);
            var entry = new MethodNode(ACC_PUBLIC | ACC_STATIC, original.name, original.desc, original.signature, null);
            entry.visibleAnnotations = new ArrayList<>(List.of(annotation));
            original.access = (original.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
            int slot = 0;
            for (var arg : Type.getArgumentTypes(original.desc)) {
                entry.instructions.add(new VarInsnNode(arg.getOpcode(ILOAD),slot));
                slot += arg.getSize();
            }
            entry.instructions.add(new MethodInsnNode(INVOKESTATIC,source.name,original.name,original.desc,(source.access & ACC_INTERFACE) != 0));
            entry.instructions.add(new InsnNode(Type.getReturnType(original.desc).getOpcode(IRETURN)));
            out.methods.add(entry);
        }
        return out;
    }
}
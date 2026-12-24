package com.hp.legacybridge.boot;

import java.util.Set;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

/** 同一个前置包里同时包含两种加载器的类。必须明确选择 NeoForge 的入口和事件总线。 */
final class KotlinCalls {
    static final String ROOT = "thedarkcolour/kotlinforforge/";
    private static final String NATIVE = ROOT + "neoforge/";
    private static final String HOLDER = Api.LIB + "KotlinHolder";
    private KotlinCalls() {}

    static String map(String name) {
        if (name.startsWith(NATIVE)) return name;
        String type = name.substring(ROOT.length());
        return switch (type) {
            case "forge/ObjectHolderDelegate", "forge/KDeferredRegisterKt" -> HOLDER;
            default -> NATIVE + type;
        };
    }

    private static boolean config(String owner, String name) {
        return owner.equals(NATIVE + "forge/ForgeKt") && name.equals("registerConfig");
    }

    static Handle handle(Handle h) {
        return config(h.getOwner(), h.getName())
                ? new Handle(h.getTag(), HOLDER, h.getName(), h.getDesc(), false) : h;
    }

    static void patch(ClassNode node, Set<String> errors) {
        for (var method : node.methods) for (var insn : method.instructions) {
            if (!(insn instanceof MethodInsnNode call) || !call.owner.startsWith(NATIVE)) continue;
            if (config(call.owner, call.name)) call.owner = HOLDER;
            else if (call.owner.equals(NATIVE + "forge/CapabilityUtilKt")
                    || call.owner.equals(NATIVE + "forge/ForgeKt") && call.name.startsWith("addGenericListener")
                    || call.owner.equals(NATIVE + "KotlinModContainer") && Set.of("getMod", "matches", "acceptEvent").contains(call.name)
                    || call.owner.startsWith(NATIVE + "KotlinLanguageProvider"))
                errors.add("Unsupported Kotlin for Forge API " + call.owner + "." + call.name + call.desc);
        }
    }
}

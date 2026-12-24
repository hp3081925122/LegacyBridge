package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;
import static com.hp.legacybridge.boot.Names.*;
import static org.objectweb.asm.Opcodes.*;

/** 将旧值参数和新版注册表引用在调用点双向桥接，不改变模组自身的方法签名。 */
final class ValueCalls {
    private static final String BOX = "L" + HOLDER + ";";
    private static final String REF = "L" + HOLDER + "$Reference;";
    private static final String ENCHANTMENT = "L" + MAGIC + ";";
    private static final Set<String> VALUES = Set.of(ENCHANTMENT,"L" + MC + "world/effect/MobEffect;",
            "L" + MC + "world/entity/ai/attributes/Attribute;", "L" + MC + "world/level/gameevent/GameEvent;",
            "L" + MC + "sounds/SoundEvent;", "L" + MC + "world/item/alchemy/Potion;");
    private final Api api;
    ValueCalls(Api api) { this.api = api; }

    private static void unwrap(InsnList list, AbstractInsnNode after, String desc) {
        var out = new InsnList();
        if (desc.equals(ENCHANTMENT)) out.add(direct(MAGIC,"of","(" + BOX + ")" + ENCHANTMENT));
        else {
            out.add(direct(LIB + "References", "value", "(" + BOX + ")Ljava/lang/Object;"));
            out.add(new TypeInsnNode(CHECKCAST, Type.getType(desc).getInternalName()));
        }
        list.insert(after, out);
    }

    boolean field(InsnList list, FieldInsnNode field) {
        if (field.getOpcode() != GETSTATIC && field.getOpcode() != GETFIELD) return false;
        if (!VALUES.contains(field.desc) || !tracked(field.owner) || api.link(field.owner,field.name,field.desc) != null) return false;
        if (field.owner.equals(ENCH + "s") && field.desc.equals(ENCHANTMENT)) {
            field.desc = "L" + KEY + ";";
            list.insert(field,direct(MAGIC,"of","(" + field.desc + ")" + ENCHANTMENT));
            return true;
        }
        for (String desc : List.of(BOX, REF)) {
            var target = api.link(field.owner,field.name,desc);
            if (target == null || target.isStatic() != (field.getOpcode() == GETSTATIC)) continue;
            unwrap(list,field,field.desc);
            field.desc = desc;
            return true;
        }
        return false;
    }
    private static String boxed(String desc) {
        for (String value : VALUES) if (desc.contains(value)) desc = desc.replace(value, BOX);
        return desc;
    }
    static void reorder(MethodNode method, MethodInsnNode call, int... order) {
        Type[] types = Type.getArgumentTypes(call.desc);
        var list = new InsnList();
        int[] locals = new int[types.length];
        for (int i = types.length - 1; i >= 0; i--) {
            locals[i] = method.maxLocals;
            method.maxLocals += types[i].getSize();
            list.add(new VarInsnNode(types[i].getOpcode(ISTORE), locals[i]));
        }
        for (int i : order) list.add(new VarInsnNode(types[i].getOpcode(ILOAD), locals[i]));
        method.instructions.insertBefore(call, list);
    }
    boolean adjust(MethodNode body, MethodInsnNode call) {
        String original = call.desc;
        String updated = boxed(original);
        if (updated.equals(original) || api.link(call.owner,call.name,original) != null) return false;
        var link = api.link(call.owner,call.name,updated);
        if (link == null || !tracked(link.owner())) return false;
        Type[] args = Type.getArgumentTypes(original);
        int first = 0;
        while (first < args.length && !VALUES.contains(args[first].getDescriptor())) first++;
        if (first < args.length) {
            var pre = new InsnList();
            int[] slots = new int[args.length];
            for (int i = args.length - 1; i > first; i--) {
                slots[i] = body.maxLocals;
                body.maxLocals += args[i].getSize();
                pre.add(new VarInsnNode(args[i].getOpcode(ISTORE), slots[i]));
            }
            for (int i = first; i < args.length; i++) {
                if (i > first) pre.add(new VarInsnNode(args[i].getOpcode(ILOAD),slots[i]));
                String arg = args[i].getDescriptor();
                if (VALUES.contains(arg)) pre.add(direct(LIB + (arg.equals(ENCHANTMENT) ? "EnchantmentsCompat" : "References"), "wrap", "(" + arg + ")" + BOX));
            }
            body.instructions.insertBefore(call, pre);
        }
        String out = Type.getReturnType(original).getDescriptor();
        if (VALUES.contains(out)) unwrap(body.instructions,call,out);
        call.desc = updated;
        return true;
    }
}
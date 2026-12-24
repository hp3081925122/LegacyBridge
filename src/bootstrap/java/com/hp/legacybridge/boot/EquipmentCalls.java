package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static com.hp.legacybridge.boot.Calls.*;

/** 只在旧工具构造器和直接继承点替换父类。所有公开参数与 instanceof 保持原生物品类型。 */
final class EquipmentCalls {
    private static final String P = MC + "world/item/";
    private static final String RT = LIB + "item/";
    static final String ARMOR = RT + "LegacyArmor";
    static final String TIERS = RT + "TierOrder";
    static final String TIER = P + "Tier";
    private static final String TOOLS = RT + "LegacyTools$";
    private static final String EQUIP = RT + "Equipment";
    private static final String MATERIAL = "L" + ARMOR + "$Material;";
    private static final String SLOT = "L" + MC + "world/entity/EquipmentSlot;";
    private static final String MAP = "Lcom/google/common/collect/Multimap;";
    private static final String MODS = "L" + P + "component/ItemAttributeModifiers;";
    private static final String IS = "L" + STACK + ";";
    private static final String ARMOR_ITEM = P + "ArmorItem";
    private static final String LIVING = "L" + MC + "world/entity/LivingEntity;";
    private static final String ENTITY_DESC = "L" + ENTITY + ";";
    private static final String OLD_TEXTURE = "(" + IS + ENTITY_DESC + SLOT + "Ljava/lang/String;)Ljava/lang/String;";
    private static final String NEW_TEXTURE = "(" + IS + ENTITY_DESC + SLOT + "L" + P + "ArmorMaterial$Layer;Z)L" + ID + ";";
    private static final Map<String,String> BASES = Map.of(P + "SwordItem",TOOLS + "Sword",P + "PickaxeItem",TOOLS + "Pick",
            P + "AxeItem",TOOLS + "Axe",P + "HoeItem",TOOLS + "Hoe",P + "ShovelItem",TOOLS + "Shovel",
            P + "DiggerItem",TOOLS + "Digger", ARMOR_ITEM,ARMOR + "$Worn",
            MC+"world/level/block/StairBlock", LIB+"LegacyContent$Stair", P+"trading/MerchantOffer", LIB+"LegacyContent$Offer");
    private static final Set<String> CHANGED = Set.of("getUseDuration","getChargeDuration","getAttackDamage","getAttributeModifiers",
            "getDefaultAttributeModifiers","isCorrectToolForDrops","getMaterial","getTag","getLevel","defaultDurability","durability");
    private final Api api;
    private final Names names;
    EquipmentCalls(Api api, Names names) { this.api=api; this.names=names; }
    void parent(ClassNode type) {
        if (type.superName == null) return;
        var target = BASES.get(type.superName);
        if (target != null) {
            if (type.signature != null) type.signature = type.signature.replace("L" + type.superName + ";","L" + target + ";");
            type.superName = target;
        }
        if (type.interfaces.remove(TIER)) {
            type.interfaces.add(TIERS + "$Ranked");
            if (type.signature != null) type.signature = type.signature.replace("L" + TIER + ";","L" + TIERS + "$Ranked;");
        }
        if (api.inherits(type.name,ITEM) && type.methods.stream().anyMatch(m -> !m.name.startsWith("<") && m.name.equals("getDefaultAttributeModifiers")
                && m.desc.equals("(" + SLOT + ")" + MAP))) mark(type,EQUIP + "$Slots");
    }
    private static void mark(ClassNode type,String itf) {
        if (!type.interfaces.contains(itf)) type.interfaces.add(itf);
    }
    private boolean helper(MethodInsnNode m, String target,String receiver) {
        String desc = m.getOpcode()==INVOKESTATIC ? m.desc : withReceiver(receiver,m.desc);
        var link = api.link(target,m.name,desc);
        if (link == null || !link.isStatic()) return false;
        redirect(m,target,m.name,desc);
        return true;
    }
    private void constructor(MethodInsnNode m) {
        var replacement = BASES.get(m.owner);
        if (replacement != null) m.owner = replacement;
    }
    private void call(InsnList list,MethodInsnNode m) {
        String owner=m.owner;
        if (m.name.equals("<init>")) { constructor(m); return; }
        if (!CHANGED.contains(m.name)) return;
        if (m.name.equals("getLevel") || m.name.equals("getTag")) {
            if (api.inherits(owner,TIER) && api.link(owner,m.name,m.desc)==null && helper(m,TIERS,TIER)) return;
        }
        if (owner.equals(ITEM + "$Properties") && (m.name.equals("defaultDurability") || m.name.equals("durability"))) {
            names.features.add("ToolDurability");
            helper(m,EQUIP,owner);
            return;
        }
        if (owner.equals(STACK) && helper(m,EQUIP,owner)) return;
        if (!api.inherits(owner,ITEM)) return;
        if (api.link(owner,m.name,m.desc)!=null) return;
        if (m.name.equals("getMaterial") && m.desc.equals("()" + MATERIAL) && api.inherits(owner,ARMOR_ITEM)) {
            if (m.getOpcode()==INVOKESPECIAL) {
                m.desc="()L" + HOLDER + ";";
                list.insert(m,direct(ARMOR,"unwrap","(L" + HOLDER + ";)" + MATERIAL));
            } else helper(m,ARMOR,ARMOR_ITEM);
            return;
        }
        if (m.getOpcode()==INVOKESPECIAL) {
            if (m.name.equals("getDefaultAttributeModifiers") && m.desc.equals("(" + SLOT + ")" + MAP)) {
                list.insertBefore(m,new InsnNode(SWAP));
                m.desc = "()" + MODS;
                list.insert(m,direct(EQUIP,"extract","(" + SLOT + MODS + ")" + MAP));
                return;
            }
            if (m.name.equals("getAttributeModifiers") && m.desc.equals("(" + SLOT + IS + ")" + MAP)) {
                list.insertBefore(m,new InsnNode(POP));
                redirect(m,EQUIP,"getDefaultAttributeModifiers","(L" + ITEM + ";" + SLOT + ")" + MAP);
                return;
            }
            if (m.name.equals("getUseDuration") && m.desc.equals("(" + IS + ")I")) {
                if (owner.equals(P + "CrossbowItem")) {
                    list.insertBefore(m,new InsnNode(SWAP));
                    list.insertBefore(m,new InsnNode(POP));
                    redirect(m,EQUIP,"crossbowDuration","(" + IS + ")I");
                } else {
                    list.insertBefore(m,new InsnNode(ACONST_NULL));
                    m.desc = "(" + IS + LIVING + ")I";
                }
                return;
            }
            if (m.name.equals("getAttackDamage") && m.desc.equals("()F") && BASES.containsKey(owner)) {
                m.owner = BASES.get(owner);
                return;
            }
        }
        helper(m,EQUIP,ITEM);
    }
    private Handle adapt(Handle h) {
        if (h.getTag()==H_NEWINVOKESPECIAL && BASES.containsKey(h.getOwner()))
            return new Handle(h.getTag(),BASES.get(h.getOwner()),h.getName(),h.getDesc(),false);
        if (h.getTag()==H_INVOKEINTERFACE || h.getTag()==H_INVOKEVIRTUAL) {
            if (!(h.getName().equals("getLevel") || h.getName().equals("getTag") || h.getName().equals("getUseDuration")
                    || h.getName().equals("getMaterial") || h.getName().equals("getAttributeModifiers")
                    || h.getName().equals("getDefaultAttributeModifiers"))) return h;
            var m = new MethodInsnNode(h.isInterface()?INVOKEINTERFACE:INVOKEVIRTUAL,h.getOwner(),h.getName(),h.getDesc(),h.isInterface());
            call(new InsnList(),m);
            if (m.getOpcode()==INVOKESTATIC) return new Handle(H_INVOKESTATIC,m.owner,m.name,m.desc,false);
        }
        return h;
    }
    void patch(MethodNode body) {
        var list = body.instructions;
        for (var op : list.toArray()) {
            if (op instanceof TypeInsnNode type && op.getOpcode()==NEW && BASES.containsKey(type.desc)) type.desc=BASES.get(type.desc);
            else if (op instanceof MethodInsnNode m) call(list,m);
            else if (op instanceof FieldInsnNode field && field.getOpcode()==GETSTATIC && field.owner.equals(STACK)
                    && field.name.equals("ATTRIBUTE_MODIFIER_FORMAT")) field.owner=P + "component/ItemAttributeModifiers";
            else if (op instanceof FieldInsnNode field && field.getOpcode()==GETFIELD && (field.name.equals("material") || field.name.equals("knockbackResistance")) && api.inherits(field.owner,ARMOR_ITEM)) {
                if (field.name.equals("material") && field.desc.equals(MATERIAL))
                    list.set(field,direct(ARMOR,"getMaterial","(L" + ARMOR_ITEM + ";)" + MATERIAL));
                if (field.name.equals("knockbackResistance") && field.desc.equals("F") && api.link(field.owner,field.name,field.desc)==null)
                    list.set(field,direct(ARMOR,"knockback","(L" + ARMOR_ITEM + ";)F"));
            } else if (op instanceof InvokeDynamicInsnNode dyn) {
                for (int i=0;i<dyn.bsmArgs.length;i++) if (dyn.bsmArgs[i] instanceof Handle h) dyn.bsmArgs[i]=adapt(h);
            } else if (op instanceof LdcInsnNode ldc && ldc.cst instanceof Handle h) ldc.cst=adapt(h);
        }
    }
    boolean forward(ClassNode type,MethodNode old,Collection<MethodNode> generated) {
        if ((old.access & (ACC_PRIVATE|ACC_STATIC))!=0) return false;
        if (old.name.equals("getLevel") && old.desc.equals("()I") && api.inherits(type.name,TIER)) return true;
        if (!CHANGED.contains(old.name) && !old.name.equals("getArmorTexture") && !old.name.equals("getEquipSound")) return false;
        if (!api.inherits(type.name,ITEM)) return false;
        if (old.name.equals("getAttackDamage") && old.desc.equals("()F") && BASES.containsValue(type.superName)) return true;
        String name=old.name, desc, target=null, itf=null;
        if (name.equals("getDefaultAttributeModifiers") && old.desc.equals("(" + SLOT + ")" + MAP)) {
            itf=EQUIP + "$Slots"; desc="()" + MODS; target="collect";
        } else if (name.equals("getAttributeModifiers") && old.desc.equals("(" + SLOT + IS + ")" + MAP)) {
            itf=EQUIP + "$PerStack"; name="getDefaultAttributeModifiers"; desc="(" + IS + ")" + MODS; target="collect";
        } else if (name.equals("getArmorTexture") && old.desc.equals(OLD_TEXTURE)) {
            itf=ARMOR + "$Texture"; desc=NEW_TEXTURE; target="texture";
        } else if (name.equals("getUseDuration") && old.desc.equals("(" + IS + ")I")) {
            itf=EQUIP + "$Duration"; desc="(" + IS + LIVING + ")I";
        } else if (name.equals("isCorrectToolForDrops") && old.desc.equals("(L" + STATE + ";)Z")) {
            desc="(" + IS + "L" + STATE + ";)Z";
        } else if (name.equals("getEquipSound") && old.desc.equals("()L" + MC + "sounds/SoundEvent;")) {
            desc="()L" + HOLDER + ";";
        } else return false;
        if (itf != null) mark(type,itf);
        for (var fn : type.methods) if (fn.name.equals(name) && fn.desc.equals(desc)) return true;
        var fn = new MethodNode(ACC_PUBLIC|ACC_SYNTHETIC|ACC_BRIDGE,name,desc,null,null);
        fn.instructions.add(new VarInsnNode(ALOAD,0));
        if (target != null) {
            int slot = 1;
            for (var arg : Type.getArgumentTypes(desc)) {
                fn.instructions.add(new VarInsnNode(arg.getOpcode(ILOAD),slot));
                slot+=arg.getSize();
            }
            fn.instructions.add(direct(target.equals("texture")?ARMOR:EQUIP,target,withReceiver(itf,desc)));
        } else {
            if (name.equals("getUseDuration")) fn.instructions.add(new VarInsnNode(ALOAD,1));
            if (name.equals("isCorrectToolForDrops")) fn.instructions.add(new VarInsnNode(ALOAD,2));
            fn.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,type.name,old.name,old.desc,false));
            if (name.equals("getEquipSound")) fn.instructions.add(direct(LIB + "References","wrap","(L" + MC + "sounds/SoundEvent;)L" + HOLDER + ";"));
        }
        fn.instructions.add(new InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)));
        generated.add(fn);
        return true;
    }
}
package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;
import static org.objectweb.asm.Opcodes.*;

/** 只重写已核对的 Curios 调用。新旧方法并存时保留旧入口，补齐原生调度调用的新入口。 */
final class CuriosCalls {
    static final String ROOT = "top/theillusivec4/curios/api/";
    private static final String EXPORT = LIB + "cap/CuriosExport$Items";
    private static final String MARKER = "L" + LIB + "cap/CuriosExport$Provider;";
    private static final String TRIGGER = "top/theillusivec4/curios/common/util/EquipCurioTrigger$";
    private static final String INTERNAL = "top/theillusivec4/curios/common/capability/CurioItemCapability";
    private static final String HELP = LIB + "curios/CuriosBridge";
    private static final String API = ROOT + "CuriosApi";
    private static final String CAP = ROOT + "type/capability/ICurio";
    private static final String EVENT = ROOT + "event/Curio";
    private static final String ATTRIBUTE = EVENT + "AttributeModifierEvent";
    private static final String SLOT = "L" + ROOT + "SlotContext;";
    private static final String STACK = "L" + MC + "world/item/ItemStack;";
    private static final String LIVING = "L" + MC + "world/entity/LivingEntity;";
    private static final String DAMAGE = "L" + MC + "world/damagesource/DamageSource;";
    private static final String LOOT = "L" + MC + "world/level/storage/loot/LootContext;";
    private static final String MAP = "Lcom/google/common/collect/Multimap;";
    private static final String UUID = "Ljava/util/UUID;";
    private static final String ID = "L" + MC + "resources/ResourceLocation;";
    private static final String LAZY = "L" + LIB + "cap/LazyOptional;";
    private CuriosCalls() {}

    static String map(String name) {
        return switch (name) {
            case TRIGGER + "Instance" -> TRIGGER + "TriggerInstance";
            case EVENT + "EquipEvent" -> EVENT + "CanEquipEvent";
            case EVENT + "UnequipEvent" -> EVENT + "CanUnequipEvent";
            default -> name;
        };
    }

    private static void callback(Api api,ClassNode node,MethodNode old,List<MethodNode> generated) {
        if ((old.access & (ACC_STATIC | ACC_PRIVATE)) != 0) return;
        boolean attr = old.name.equals("getAttributeModifiers");
        if (!attr && !old.name.equals("getLootingLevel")) return;
        boolean item = old.desc.endsWith(STACK + ")" + (attr ? MAP : "I"));
        String tail = (item ? STACK : "") + ")" + (attr ? MAP : "I");
        if (!old.desc.equals("(" + SLOT + (attr ? UUID : DAMAGE + LIVING + "I") + tail)
                || !api.inherits(node.name,CAP + (item ? "Item" : ""))) return;
        String target = "(" + SLOT + (attr ? ID : LOOT) + tail;
        if (node.methods.stream().anyMatch(m -> m.name.equals(old.name) && m.desc.equals(target))) return;
        var bridge = new MethodNode(ACC_PUBLIC | ACC_BRIDGE | ACC_SYNTHETIC,old.name,target,null,null);
        var out = bridge.instructions;
        out.add(new VarInsnNode(ALOAD,0));
        out.add(new VarInsnNode(ALOAD,1));
        out.add(new VarInsnNode(ALOAD,2));
        if (attr) {
            out.add(direct(LIB + "Modifiers","uuid","(" + ID + ")" + UUID));
        } else {
            out.add(direct(HELP,"damage","(" + LOOT + ")" + DAMAGE));
            out.add(new VarInsnNode(ALOAD,2));
            out.add(direct(HELP,"victim","(" + LOOT + ")" + LIVING));
            out.add(new VarInsnNode(ALOAD,1));
            out.add(direct(HELP,"baseLooting","(" + SLOT + ")I"));
        }
        if (item) out.add(new VarInsnNode(ALOAD,3));
        boolean itf = (node.access & ACC_INTERFACE) != 0;
        out.add(new MethodInsnNode(itf ? INVOKEINTERFACE : INVOKEVIRTUAL,node.name,old.name,old.desc,itf));
        if (attr) out.add(direct(HELP,"wrap","(" + MAP + ")" + MAP));
        out.add(new InsnNode(attr ? ARETURN : IRETURN));
        generated.add(bridge);
    }

    private static void call(Api api,MethodInsnNode m) {
        if (!m.owner.startsWith(ROOT)) return;
        if (m.owner.equals(EVENT + "CanEquipEvent") || m.owner.equals(EVENT + "CanUnequipEvent")) {
            String action = m.owner.equals(EVENT + "CanEquipEvent") ? "Equip" : "Unequip";
            if (m.name.equals("setResult")) m.name = "set" + action + "Result";
            if (m.name.equals("getResult")) m.name = "get" + action + "Result";
        }
        if (m.name.equals("getLootingLevel") && m.getOpcode()!=INVOKESPECIAL) return;
        String desc = m.getOpcode() == INVOKESTATIC ? m.desc : withReceiver(m.owner,m.desc);
        if (api.link(HELP,m.name,desc) != null) redirect(m,HELP,m.name,desc);
    }
    private static Handle handle(Api api,Handle h) {
        if (!h.getOwner().startsWith(ROOT) || h.getTag()<H_INVOKEVIRTUAL || h.getTag()==H_NEWINVOKESPECIAL) return h;
        int op = switch(h.getTag()) {
            case H_INVOKESTATIC -> INVOKESTATIC;
            case H_INVOKESPECIAL -> INVOKESPECIAL;
            case H_INVOKEINTERFACE -> INVOKEINTERFACE;
            default -> INVOKEVIRTUAL;
        };
        var m = new MethodInsnNode(op,h.getOwner(),h.getName(),h.getDesc(),h.isInterface());
        call(api,m);
        return new Handle(m.getOpcode()==INVOKESTATIC ? H_INVOKESTATIC : h.getTag(),m.owner,m.name,m.desc,m.itf);
    }
    /** 触发器改为四个可选条件。只把本次构造参数中的旧 ANY 常量转换为空条件。 */
    private static void trigger(MethodNode method,MethodInsnNode call) {
        String path = "L" + MC + "advancements/critereon/";
        if (!call.owner.equals(TRIGGER + "TriggerInstance") || !call.name.equals("<init>")
                || !call.desc.equals("(" + path + "ContextAwarePredicate;" + path + "ItemPredicate;"
                + path + "LocationPredicate;L" + ROOT + "SlotPredicate;)V")) return;
        var types = org.objectweb.asm.Type.getArgumentTypes(call.desc);
        var list = method.instructions;
        var p = call.getPrevious();
        for (int k = types.length-1; k >= 0 && p != null; k--) {
            while (p instanceof LabelNode || p instanceof LineNumberNode) p = p.getPrevious();
            if (p == null) break;
            var previous = p.getPrevious();
            if (p instanceof FieldInsnNode f && f.getOpcode()==GETSTATIC && f.name.equals("ANY")
                    && f.owner.equals(types[k].getInternalName()) && f.desc.equals(types[k].getDescriptor()))
                list.set(p,new InsnNode(ACONST_NULL));
            else if (p.getOpcode()!=ALOAD && p.getOpcode()!=ACONST_NULL) break;
            p = previous;
        }
        int start = method.maxLocals;
        method.maxLocals += types.length;
        for (int k = types.length-1; k >= 0; k--) list.insertBefore(call,new VarInsnNode(ASTORE,start+k));
        for (int k = 0; k < types.length; k++) {
            list.insertBefore(call,new VarInsnNode(ALOAD,start+k));
            list.insertBefore(call,direct("java/util/Optional","ofNullable","(Ljava/lang/Object;)Ljava/util/Optional;"));
        }
        call.desc = "(" + "Ljava/util/Optional;".repeat(types.length) + ")V";
    }
    private static void mark(ClassNode node) {
        if (node.visibleAnnotations == null) node.visibleAnnotations = new ArrayList<>();
        if (node.visibleAnnotations.stream().noneMatch(a -> a.desc.equals(MARKER)))
            node.visibleAnnotations.add(new AnnotationNode(MARKER));
    }
    private static void capability(Api api,ClassNode node,MethodNode method,FieldInsnNode field,Set<String> errors) {
        if (!field.owner.equals(ROOT + "CuriosCapability") || field.getOpcode()!=GETSTATIC || field.name.startsWith("ID_")) return;
        var next = field.getNext();
        while (next instanceof LineNumberNode) next = next.getNext();
        if (next instanceof MethodInsnNode m && m.getOpcode()==INVOKEVIRTUAL && m.name.equals("getCapability")
                && m.desc.equals("(" + field.desc + ")" + LAZY) && (field.name.equals("INVENTORY") || field.name.equals("ITEM"))) {
            boolean item = field.name.equals("ITEM");
            redirect(m,HELP,item ? "getCurio" : "inventory","(" + (item ? STACK : "L" + MC + "world/entity/Entity;") + ")" + LAZY);
            method.instructions.remove(field);
        } else if (field.name.equals("ITEM") && api.link(EXPORT,field.name,field.desc)!=null) {
            field.owner = EXPORT;
            mark(node);
        } else errors.add("Unsupported Curios capability provider or indirect access: " + field.name);
    }
    static void patch(Api api,ClassNode node,List<MethodNode> generated,Set<String> errors) {
        for (var method : node.methods) {
            callback(api,node,method,generated);
            for (var insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode m) {
                    trigger(method,m);
                    if (m.owner.equals(ATTRIBUTE) && m.name.equals("<init>") && m.desc.equals("(" + STACK + SLOT + UUID + MAP + ")V")) {
                        var list = method.instructions;
                        list.insertBefore(m,direct(HELP,"wrap","(" + MAP + ")" + MAP));
                        list.insertBefore(m,new InsnNode(SWAP));
                        list.insertBefore(m,direct(LIB + "Modifiers","key","(" + UUID + ")" + ID));
                        list.insertBefore(m,new InsnNode(SWAP));
                        m.desc = m.desc.replace(UUID,ID);
                    }
                    if ((m.owner.equals(API) && m.name.equals("createCurioProvider"))
                            || (m.owner.equals(INTERNAL) && m.name.equals("createProvider"))) {
                        if (api.link(EXPORT,"createCurioProvider",m.desc)!=null) {
                            redirect(m,EXPORT,"createCurioProvider",m.desc);
                            mark(node);
                        } else errors.add("Curios item providers require the Forge capability bridge");
                    }
                    call(api,m);
                } else if (insn instanceof FieldInsnNode f) capability(api,node,method,f,errors);
                else if (insn instanceof InvokeDynamicInsnNode indy) {
                    for (int k=0;k<indy.bsmArgs.length;k++) if (indy.bsmArgs[k] instanceof Handle h) indy.bsmArgs[k]=handle(api,h);
                } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Handle h) ldc.cst=handle(api,h);
            }
        }
    }
}

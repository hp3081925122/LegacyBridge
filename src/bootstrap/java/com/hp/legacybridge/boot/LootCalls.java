package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static com.hp.legacybridge.boot.Calls.*;

/** 仅转换目标确认为战利品表的参数。其他注册表也用资源键，不能按描述符全局替换。 */
final class LootCalls {
    static final String LOOT=MC+"world/level/storage/loot/", BUILT=LOOT+"BuiltInLootTables";
    static final String TABLES=LIB+"LegacyTables", AMOUNT=LIB+"event/Looting";
    static final String LOCATION="L"+ID+";", RESOURCE="L"+KEY+";";
    static final String REGISTER="("+LOCATION+")"+LOCATION, NOW="("+RESOURCE+")"+RESOURCE;
    private static final String LIVING_ENTITY=MC+"world/entity/LivingEntity", SERVER="L"+MC+"server/level/ServerLevel;";
    private static final String SOURCE="L"+MC+"world/damagesource/DamageSource;";
    private static final String CUSTOM="dropCustomDeathLoot", ALL="dropAllDeathLoot";
    private static final String CUSTOM_OLD="("+SOURCE+"IZ)V", CUSTOM_NEW="("+SERVER+SOURCE+"Z)V";
    private static final String ALL_OLD="("+SOURCE+")V", ALL_NEW="("+SERVER+SOURCE+")V";

    static void patch(Api api,Names names,MethodNode body) {
        var list=body.instructions;
        for (var insn:list.toArray()) {
            if (insn instanceof FieldInsnNode field && field.getOpcode()==GETSTATIC && field.owner.equals(BUILT)
                    && field.desc.equals(LOCATION) && api.link(BUILT,field.name,RESOURCE)!=null) {
                field.desc=RESOURCE;
                list.insert(field,direct(TABLES,"location","("+RESOURCE+")"+LOCATION));
            }
            if (!(insn instanceof MethodInsnNode m)) continue;
            if ((m.name.equals("getLootTable") || m.name.equals("getDefaultLootTable"))
                    && m.desc.equals("()"+LOCATION) && api.link(m.owner,m.name,m.desc)==null
                    && api.link(m.owner,m.name,"()"+RESOURCE)!=null) {
                m.desc="()"+RESOURCE;
                list.insert(m,direct(TABLES,"location","("+RESOURCE+")"+LOCATION));
                continue;
            }
            if (m.owner.equals(BUILT) && m.name.equals("register") && m.desc.equals(REGISTER)) {
                list.insertBefore(m,direct(TABLES,"key","("+LOCATION+")"+RESOURCE));
                m.desc=NOW;
                list.insert(m,direct(TABLES,"location","("+RESOURCE+")"+LOCATION));
                continue;
            }
            if (m.getOpcode()==INVOKESTATIC && m.name.equals("setLootTable") && m.owner.equals(MC+"world/level/block/entity/RandomizableContainerBlockEntity")
                    && m.desc.equals("(L"+MC+"world/level/BlockGetter;L"+MC+"util/RandomSource;L"+MC+"core/BlockPos;"+LOCATION+")V")) {
                m.name="setBlockEntityLootTable";
                m.owner=MC+"world/RandomizableContainer";
                m.itf=true;
            }
            if ((m.name.equals("lootTableReference") || m.name.equals("setLootTable")
                    || m.name.equals("setLootTableSeed") || m.name.equals("setBlockEntityLootTable"))
                    && m.desc.contains(LOCATION) && api.link(m.owner,m.name,m.desc)==null) {
                String modern=m.desc.replace(LOCATION,RESOURCE);
                if (api.link(m.owner,m.name,modern)==null) continue;
                String args=m.desc.substring(0,m.desc.indexOf(')'));
                boolean seed=args.endsWith(LOCATION+"J");
                if (!seed && !args.endsWith(LOCATION)) continue;
                if (seed) {
                    list.insertBefore(m,new InsnNode(DUP2_X1));
                    list.insertBefore(m,new InsnNode(POP2));
                }
                list.insertBefore(m,direct(TABLES,"key","("+LOCATION+")"+RESOURCE));
                if (seed) {
                    list.insertBefore(m,new InsnNode(DUP_X2));
                    list.insertBefore(m,new InsnNode(POP));
                }
                m.desc=modern;
                continue;
            }
            boolean custom=m.name.equals(CUSTOM) && m.desc.equals(CUSTOM_OLD);
            boolean all=m.name.equals(ALL) && m.desc.equals(ALL_OLD);
            if ((!custom && !all) || !api.inherits(m.owner,LIVING_ENTITY) || api.link(m.owner,m.name,m.desc)!=null) continue;
            names.features.add("Looting");
            int src=body.maxLocals++;
            if (custom) {
                list.insertBefore(m,new VarInsnNode(ISTORE,body.maxLocals++));
                list.insertBefore(m,new InsnNode(POP));
            }
            list.insertBefore(m,new VarInsnNode(ASTORE,src));
            list.insertBefore(m,new InsnNode(DUP));
            list.insertBefore(m,direct(AMOUNT,"server","(L"+LIVING_ENTITY+";)"+SERVER));
            list.insertBefore(m,new VarInsnNode(ALOAD,src));
            if (custom) list.insertBefore(m,new VarInsnNode(ILOAD,src+1));
            m.desc=custom ? CUSTOM_NEW : ALL_NEW;
        }
    }
    static boolean forward(Api api,Names names,ClassNode type,MethodNode old,Collection<MethodNode> generated) {
        if ((old.access&(ACC_STATIC|ACC_PRIVATE))!=0) return false;
        boolean table=(old.name.equals("getLootTable") || old.name.equals("getDefaultLootTable"))
                && old.desc.equals("()"+LOCATION) && api.link(type.superName,old.name,"()"+RESOURCE)!=null;
        boolean custom=old.name.equals(CUSTOM) && old.desc.equals(CUSTOM_OLD);
        boolean all=old.name.equals(ALL) && old.desc.equals(ALL_OLD);
        if (!table && (!(custom||all) || !api.inherits(type.name,LIVING_ENTITY))) return false;
        String desc=table ? "()"+RESOURCE : (custom?CUSTOM_NEW:ALL_NEW);
        var method=new MethodNode(ACC_PUBLIC|ACC_BRIDGE|ACC_SYNTHETIC,old.name,desc,null,null);
        var code=method.instructions;
        code.add(new VarInsnNode(ALOAD,0));
        if (!table) {
            names.features.add("Looting");
            code.add(new VarInsnNode(ALOAD,2));
            if (custom) {
                code.add(new VarInsnNode(ALOAD,0));
                code.add(new VarInsnNode(ALOAD,2));
                code.add(direct(AMOUNT,"forDrop","(L"+LIVING_ENTITY+";"+SOURCE+")I"));
                code.add(new VarInsnNode(ILOAD,3));
            }
        }
        code.add(new MethodInsnNode(INVOKEVIRTUAL,type.name,old.name,old.desc,false));
        if (table) code.add(direct(TABLES,"key","("+LOCATION+")"+RESOURCE));
        code.add(new InsnNode(table ? ARETURN : RETURN));
        generated.add(method);
        return true;
    }
}
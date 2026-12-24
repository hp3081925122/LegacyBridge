package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;
import static org.objectweb.asm.Opcodes.*;

/** 将 1.21 传入的注册表上下文贯穿整个旧版方块实体序列化过程，包括调用父类与异常返回。 */
final class LookupCalls {
    static final String BLOCK_ENTITY = MC + "world/level/block/entity/BlockEntity";
    static final String PROVIDER = MC + "core/HolderLookup$Provider";
    static final String ARG = "L" + PROVIDER + ";";
    static final String UTILS = LIB + "Lookups";
    static final Set<String> CALLBACKS = Set.of("load","save","saveAdditional","getUpdateTag","handleUpdateTag","onDataPacket",
            "fromTag","createTag","serializeNBT","deserializeNBT");
    static final Set<String> ADD_PARAMETER = Set.of("saveWithoutMetadata","saveWithFullMetadata","saveWithId","saveCustomOnly",
            "saveCustomAndMetadata","toJson","fromJson","fromJsonLenient","saveToItem","writeToNBT","readFromNBT",
            "toNetwork","fromNetwork","writeNbt","readNbt");
    private final Api api;
    LookupCalls(Api api) { this.api = api; }

    private record Target(String name,String desc,boolean first) {}
    private Target lookup(String owner,String name,String desc, boolean special, boolean override) {
        if (!CALLBACKS.contains(name) && (override || !ADD_PARAMETER.contains(name))) return null;
        if (desc.contains(ARG) || !override && api.link(owner,name,desc) != null) return null;
        if (name.equals("load")) {
            if (!api.inherits(owner,BLOCK_ENTITY)) return null;
            name = special || override ? "loadAdditional" : "loadWithComponents";
        }
        boolean first = name.equals("deserializeNBT");
        String modified = first ? "(" + ARG + desc.substring(1) : desc.replace(")",ARG + ")");
        var link = api.link(owner,name,modified);
        if (link == null || !tracked(link.owner()) || override && (link.flags() & (ACC_PRIVATE | ACC_STATIC | ACC_FINAL)) != 0) return null;
        return new Target(name,modified,first);
    }
    boolean patch(MethodNode body, MethodInsnNode call) {
        var target = lookup(call.owner,call.name,call.desc, call.getOpcode() == INVOKESPECIAL,false);
        if (target == null) return false;
        var list = body.instructions;
        if (target.first && Type.getArgumentCount(call.desc) != 1) return false;
        if (api.inherits(call.owner,NF + "items/ItemStackHandler")) {
            String compound = "L" + MC + "nbt/CompoundTag;";
            if (call.name.equals("deserializeNBT") && call.desc.equals("(" + compound + ")V"))
                list.insertBefore(call,direct(LIB + "LegacyItems","handlerInput","(" + compound + ")" + compound));
            if (call.name.equals("serializeNBT") && call.desc.equals("()" + compound))
                list.insert(call,direct(LIB + "LegacyItems","handlerOutput","(" + compound + ")" + compound));
        }
        list.insertBefore(call,direct(UTILS,"provider","()" + ARG));
        if (target.first) list.insertBefore(call,new InsnNode(SWAP));
        call.name = target.name;
        call.desc = target.desc;
        return true;
    }
    boolean forward(ClassNode owner, MethodNode old, Collection<MethodNode> methods) {
        var target = lookup(owner.name,old.name,old.desc,false,true);
        if (target == null) return false;
        if (owner.methods.stream().anyMatch(m -> m.name.equals(target.name) && m.desc.equals(target.desc))) return true;
        var args = Type.getArgumentTypes(target.desc);
        for (var arg : args) if (arg.getSort() != Type.OBJECT) return false;
        var generated = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, target.name, target.desc, null, null);
        var list = generated.instructions;
        int provider = target.first ? 1 : args.length;
        int previous = args.length + 1;
        list.add(new VarInsnNode(ALOAD,provider));
        list.add(direct(UTILS,"enter","(" + ARG + ")" + ARG));
        list.add(new VarInsnNode(ASTORE,previous));
        var begin = new LabelNode();
        var end = new LabelNode();
        var cleanup = new LabelNode();
        list.add(begin);
        list.add(new VarInsnNode(ALOAD,0));
        for (int i = 1; i <= args.length; i++) if (i != provider) list.add(new VarInsnNode(ALOAD,i));
        boolean itf = (owner.access & ACC_INTERFACE) != 0;
        list.add(new MethodInsnNode(itf ? INVOKEINTERFACE : INVOKEVIRTUAL,owner.name,old.name,old.desc,itf));
        list.add(end);
        list.add(new VarInsnNode(ALOAD,previous));
        list.add(direct(UTILS,"leave","(" + ARG + ")V"));
        list.add(new InsnNode(Type.getReturnType(old.desc).getOpcode(IRETURN)));
        list.add(cleanup);
        var locals = new ArrayList<Object>();
        locals.add(owner.name);
        for (var arg : args) locals.add(arg.getInternalName());
        locals.add(PROVIDER);
        list.add(new FrameNode(F_NEW,locals.size(),locals.toArray(),1,new Object[]{"java/lang/Throwable"}));
        list.add(new VarInsnNode(ALOAD,previous));
        list.add(direct(UTILS,"leave","(" + ARG + ")V"));
        list.add(new InsnNode(ATHROW));
        generated.tryCatchBlocks.add(new TryCatchBlockNode(begin,end,cleanup,null));
        methods.add(generated);
        return true;
    }
}
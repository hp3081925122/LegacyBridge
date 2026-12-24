package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;
import static org.objectweb.asm.Opcodes.*;

/** 旧动画对象和模型直接使用新版实现，仅在签名变化的边界增加转接。 */
final class GeckoCalls {
    static final String ROOT = "software/bernie/geckolib/";
    static final String MATH = "com/eliotlash/mclib/math/";
    private static final String HELP = LIB + "gecko/GeckoBridge";
    private static final String MODEL = ROOT + "model/GeoModel";
    private static final String BONE = ROOT + "cache/object/GeoBone";
    private static final String BAKED = ROOT + "cache/object/BakedGeoModel";
    private static final String ARMOR = ROOT + "renderer/GeoArmorRenderer";
    private static final String RENDERER = ROOT + "renderer/GeoRenderer";
    private static final String VARIABLE = ROOT + "loading/math/value/Variable";
    private static final String PART = "()L" + BONE + ";";
    private static final String PART_NOW = "(L" + MODEL + ";)L" + BONE + ";";
    private static final Set<String> PARTS = Set.of("getHeadBone","getBodyBone","getLeftArmBone","getRightArmBone",
            "getLeftLegBone","getRightLegBone","getLeftBootBone","getRightBootBone");
    private static final String ENTITY = ROOT + "animatable/GeoEntity";
    private static final String STATE = ROOT + "animation/AnimationState";
    private static final String ANIM = "L" + ROOT + "animatable/GeoAnimatable;";
    private static final String HANDLE = "(" + ANIM + "JL" + STATE + ";)V";
    private static final String QUERY = "(" + ANIM + "D)V";
    private static final String QUERY_NOW = "(L" + STATE + ";D)V";
    private static final String TRIGGER = "(Ljava/lang/String;Ljava/lang/String;)V";
    private static final String PACKET = ROOT + "network/packet/";
    private static final Set<String> COLORS = Set.of("preRender","postRender","actuallyRender","reRender",
            "renderFinal","renderRecursively","renderCubesOfBone","renderChildBones","renderCube","createVerticesOfQuad");
    private GeckoCalls() {}

    static String map(String name) {
        if (name.startsWith(ROOT + "core/animation/") || name.startsWith(ROOT + "core/animatable/instance/"))
            return ROOT + name.substring((ROOT + "core/").length());
        if (name.startsWith(ROOT + "core/keyframe/"))
            return ROOT + "animation/" + name.substring((ROOT + "core/").length());
        if (name.startsWith(ROOT + "network/SerializableDataTicket"))
            return ROOT + "constant/dataticket/" + name.substring((ROOT + "network/").length());
        return switch (name) {
            case ROOT + "core/animatable/GeoAnimatable" -> ROOT + "animatable/GeoAnimatable";
            case ROOT + "core/animatable/model/CoreGeoModel" -> MODEL;
            case ROOT + "core/animatable/model/CoreGeoBone" -> BONE;
            case ROOT + "core/animatable/model/CoreBakedGeoModel" -> BAKED;
            case ROOT + "core/object/Color" -> ROOT + "util/Color";
            case ROOT + "core/object/PlayState" -> ROOT + "animation/PlayState";
            case ROOT + "core/object/DataTicket" -> ROOT + "constant/dataticket/DataTicket";
            case ROOT + "core/state/BoneSnapshot" -> ROOT + "animation/state/BoneSnapshot";
            case ROOT + "core/molang/MolangQueries" -> ROOT + "loading/math/MolangQueries";
            case ROOT + "core/molang/MolangParser" -> HELP + "$Parser";
            case ROOT + "core/molang/MolangException" -> HELP + "$ParseError";
            case ROOT + "core/molang/expressions/MolangValue" -> HELP + "$Expression";
            case ROOT + "core/molang/expressions/MolangVariableHolder" -> HELP + "$Assignment";
            case ROOT + "core/molang/LazyVariable", MATH + "Variable" -> ROOT + "loading/math/value/Variable";
            case MATH + "IValue" -> ROOT + "loading/math/MathValue";
            case MATH + "Constant" -> ROOT + "loading/math/value/Constant";
            case ROOT + "GeckoLibException" -> HELP + "$ResourceError";
            case ROOT + "util/RenderUtils" -> ROOT + "util/RenderUtil";
            case ROOT + "util/ClientUtils" -> ROOT + "util/ClientUtil";
            case ROOT + "renderer/DyeableGeoArmorRenderer" -> ROOT + "renderer/specialty/DyeableGeoArmorRenderer";
            case ROOT + "renderer/DynamicGeoEntityRenderer" -> ROOT + "renderer/specialty/DynamicGeoEntityRenderer";
            case PACKET + "AnimTriggerPacket" -> PACKET + "SingletonAnimTriggerPacket";
            case PACKET + "AnimDataSyncPacket" -> PACKET + "SingletonDataSyncPacket";
            case PACKET + "EntityAnimDataSyncPacket" -> PACKET + "EntityDataSyncPacket";
            case PACKET + "BlockEntityAnimDataSyncPacket" -> PACKET + "BlockEntityDataSyncPacket";
            default -> name;
        };
    }

    private static String packed(String desc) { return desc.substring(0,desc.length()-6) + "I)V"; }
    private static void bridge(Api api,ClassNode node,MethodNode old,List<MethodNode> generated) {
        if ((old.access & (ACC_STATIC | ACC_PRIVATE)) != 0) return;
        String name = old.name;
        String desc;
        if (COLORS.contains(name) && old.desc.endsWith("IIFFFF)V")) desc = packed(old.desc);
        else if (PARTS.contains(name) && old.desc.equals(PART) && api.inherits(node.name,ARMOR)) desc = PART_NOW;
        else if (name.equals("getPackedOverlay") && old.desc.endsWith(";F)I") && api.inherits(node.name,RENDERER))
            desc = old.desc.replace(";F)I",";FF)I");
        else if (name.equals("renderInGui") && old.desc.endsWith(";II)V") && api.inherits(node.name,ROOT + "renderer/GeoItemRenderer"))
            desc = old.desc.replace(";II)V",";IIF)V");
        else if (name.equals("handleAnimations") && old.desc.equals(HANDLE)) desc = HANDLE.replace(")V","F)V");
        else if (name.equals("applyMolangQueries") && old.desc.equals(QUERY)) desc = QUERY_NOW;
        else if (name.equals("stopTriggeredAnimation") && old.desc.equals(TRIGGER) && api.inherits(node.name,ENTITY)) {
            name = "stopTriggeredAnim";
            desc = TRIGGER;
        } else return;
        var parent = api.link(node.name,name,desc);
        if (parent == null || !parent.owner().startsWith(ROOT)) return;
        var next = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE,name,desc,null,null);
        var out = next.instructions;
        out.add(new VarInsnNode(ALOAD,0));
        if (desc.equals(QUERY_NOW)) {
            if (!node.interfaces.contains(HELP + "$Queries")) node.interfaces.add(HELP + "$Queries");
            out.add(new VarInsnNode(ALOAD,1));
            out.add(new VarInsnNode(DLOAD,2));
            out.add(direct(HELP,"dispatch","(L" + HELP + "$Queries;L" + STATE + ";D)V"));
        } else {
            int local = 1;
            boolean color = COLORS.contains(name);
            Type[] args = Type.getArgumentTypes(old.desc);
            for (int i=0;i<args.length-(color ? 4 : 0);i++) {
                out.add(new VarInsnNode(args[i].getOpcode(ILOAD),local));
                local += args[i].getSize();
            }
            if (color) for (String channel : List.of("red","green","blue","alpha")) {
                out.add(new VarInsnNode(ILOAD,local));
                out.add(direct(HELP,channel,"(I)F"));
            }
            boolean itf = (node.access & ACC_INTERFACE) != 0;
            out.add(new MethodInsnNode(itf ? INVOKEINTERFACE : INVOKEVIRTUAL,node.name,old.name,old.desc,itf));
        }
        out.add(new InsnNode(Type.getReturnType(desc).getOpcode(IRETURN)));
        generated.add(next);
    }

    private static void rename(MethodInsnNode m) {
        // 原先三个核心接口在新版成为了实际类型，指令和方法句柄也必须跟随变化。
        if (m.itf && (m.owner.equals(MODEL) || m.owner.equals(BONE) || m.owner.equals(BAKED))) {
            if (m.getOpcode()==INVOKEINTERFACE) m.setOpcode(INVOKEVIRTUAL);
            m.itf = false;
        }
        if (m.owner.equals(VARIABLE) && m.name.equals("getName") && m.desc.equals("()Ljava/lang/String;")) m.name = "name";
        if (m.owner.equals(ENTITY) && m.name.equals("stopTriggeredAnimation") && m.desc.equals(TRIGGER))
            m.name = "stopTriggeredAnim";
        if (m.owner.equals(ROOT + "GeckoLib") && m.name.equals("initialize") && m.desc.equals("()V"))
            redirect(m,HELP,m.name,m.desc);
        if (m.owner.equals(ROOT + "network/GeckoLibNetwork")) {
            if (m.name.equals("send") && m.desc.equals("(Ljava/lang/Object;L" + LIB + "net/Targets$PacketTarget;)V"))
                redirect(m,HELP,m.name,m.desc);
            if (m.name.equals("getSyncedSingletonAnimatableId") || m.name.equals("getSyncedAnimatable") || m.name.equals("registerSyncedAnimatable"))
                redirect(m,ROOT + "util/GeckoLibUtil",m.name,m.desc);
        }
    }
    private static Handle handle(Handle h) {
        if (!h.getOwner().startsWith(ROOT) || h.getTag()<H_INVOKEVIRTUAL || h.getTag()==H_NEWINVOKESPECIAL) return h;
        var m = new MethodInsnNode(h.getTag()==H_INVOKESTATIC ? INVOKESTATIC : h.isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL,
                h.getOwner(),h.getName(),h.getDesc(),h.isInterface());
        rename(m);
        int tag = h.getTag()==H_INVOKEINTERFACE && !m.itf ? H_INVOKEVIRTUAL : h.getTag();
        return new Handle(tag,m.owner,m.name,m.desc,m.itf);
    }

    private static AbstractInsnNode next(AbstractInsnNode p) {
        p = p.getNext();
        while (p instanceof LabelNode || p instanceof LineNumberNode) p = p.getNext();
        return p;
    }

    /** 旧独立播放器直接调用模型的查询，不能在服务端执行新版含客户端环境的准备步骤。 */
    private static boolean prepare(MethodNode body,MethodInsnNode m) {
        int state = -1;
        MethodInsnNode fetch = null;
        VarInsnNode load = null;
        for (var p=m.getPrevious();p!=null;p=p.getPrevious()) {
            if (p instanceof MethodInsnNode prev && prev.name.equals("getAnimationProcessor") && prev.owner.equals(MODEL)
                    && next(prev) instanceof VarInsnNode store && store.getOpcode()==ASTORE
                    && next(store) instanceof VarInsnNode read && read.getOpcode()==ALOAD && read.var==store.var) {
                fetch = prev;
                load = read;
                break;
            }
            if (p instanceof JumpInsnNode || p instanceof FrameNode || p instanceof MethodInsnNode) return false;
        }
        if (fetch==null) return false;
        for (var p=fetch.getPrevious();p!=null;p=p.getPrevious()) {
            if (p instanceof VarInsnNode var && var.getOpcode()==ASTORE && var.getPrevious() instanceof MethodInsnNode init
                    && init.owner.equals(STATE) && init.name.equals("<init>")) {
                state = var.var;
                break;
            }
        }
        if (state<0) return false;
        var list = body.instructions;
        int model = body.maxLocals++;
        list.insertBefore(fetch,new InsnNode(DUP));
        list.insertBefore(fetch,new VarInsnNode(ASTORE,model));
        load.var = model;
        int time = body.maxLocals;
        body.maxLocals += 2;
        list.insertBefore(m,new VarInsnNode(DSTORE,time));
        list.insertBefore(m,new InsnNode(POP));
        list.insertBefore(m,new VarInsnNode(ALOAD,state));
        list.insertBefore(m,new VarInsnNode(DLOAD,time));
        m.owner = MODEL;
        m.name = "applyMolangQueries";
        m.desc = QUERY_NOW;
        return true;
    }
    private static void call(Api api,MethodNode method,MethodInsnNode m,Set<String> errors) {
        rename(m);
        var list = method.instructions;
        if (m.owner.equals(ROOT + "animation/AnimatableManager$ControllerRegistrar") && m.name.equals("<init>") && m.desc.equals("()V")) {
            list.insertBefore(m,new TypeInsnNode(NEW,"java/util/ArrayList"));
            list.insertBefore(m,new InsnNode(DUP));
            list.insertBefore(m,new MethodInsnNode(INVOKESPECIAL,"java/util/ArrayList","<init>","()V",false));
            m.desc = "(Ljava/util/List;)V";
            return;
        }
        if (PARTS.contains(m.name) && m.desc.equals(PART) && api.inherits(m.owner,ARMOR) && api.link(m.owner,m.name,m.desc)==null) {
            list.insertBefore(m,new InsnNode(DUP));
            list.insertBefore(m,new MethodInsnNode(INVOKEVIRTUAL,ARMOR,"getGeoModel","()L" + MODEL + ";",false));
            m.desc = PART_NOW;
            return;
        }
        if (m.name.equals("getBakedGeoModel") && m.desc.equals("(Ljava/lang/String;)L" + BAKED + ";") && api.inherits(m.owner,MODEL)
                && api.link(m.owner,m.name,m.desc)==null) {
            list.insertBefore(m,direct(Names.ID,"parse","(Ljava/lang/String;)L" + Names.ID + ";"));
            m.name = "getBakedModel";
            m.desc = "(L" + Names.ID + ";)L" + BAKED + ";";
            return;
        }
        if (m.name.equals("getPackedOverlay") && m.desc.endsWith(";F)I") && api.inherits(m.owner,RENDERER)
                && api.link(m.owner,m.name,m.desc)==null && api.link(m.owner,m.name,m.desc.replace(";F)I",";FF)I"))!=null) {
            list.insertBefore(m,direct(HELP + "$Client","partialTick","()F"));
            m.desc = m.desc.replace(";F)I",";FF)I");
            return;
        }
        if (m.name.equals("renderInGui") && m.desc.endsWith(";II)V") && api.inherits(m.owner,ROOT + "renderer/GeoItemRenderer")
                && api.link(m.owner,m.name,m.desc)==null && api.link(m.owner,m.name,m.desc.replace(";II)V",";IIF)V"))!=null) {
            list.insertBefore(m,direct(HELP + "$Client","partialTick","()F"));
            m.desc = m.desc.replace(";II)V",";IIF)V");
            return;
        }
        if (COLORS.contains(m.name) && m.desc.endsWith("IIFFFF)V") && api.inherits(m.owner,RENDERER)
                && api.link(m.owner,m.name,m.desc)==null && api.link(m.owner,m.name,packed(m.desc)) != null) {
            list.insertBefore(m,direct(HELP,"pack","(FFFF)I"));
            m.desc = packed(m.desc);
        } else if (m.name.equals("handleAnimations") && m.desc.equals(HANDLE) && api.inherits(m.owner,MODEL)) {
            list.insertBefore(m,new InsnNode(DUP));
            list.insertBefore(m,new MethodInsnNode(INVOKEVIRTUAL,STATE,"getPartialTick","()F",false));
            m.desc = HANDLE.replace(")V","F)V");
        } else if (m.name.equals("applyMolangQueries") && m.desc.equals(QUERY) && api.inherits(m.owner,MODEL)) {
            int time = method.maxLocals;
            method.maxLocals += 2;
            list.insertBefore(m,new VarInsnNode(DSTORE,time));
            list.insertBefore(m,new VarInsnNode(DLOAD,time));
            list.insertBefore(m,direct(HELP,"state","(" + ANIM + "D)L" + STATE + ";"));
            list.insertBefore(m,new VarInsnNode(DLOAD,time));
            m.desc = QUERY_NOW;
        } else if (m.owner.equals(ROOT + "animation/AnimationProcessor") && m.name.equals("preAnimationSetup") && m.desc.equals(QUERY)) {
            if (!prepare(method,m)) errors.add("Cannot recover GeckoLib animation state for " + method.name + method.desc);
        } else if (m.owner.startsWith(PACKET) && m.name.equals("<init>")) {
            // 旧构造器将缺省控制器和停止名称表示为字符串。新版记录类直接保存入参，不能向编解码器传空值。
            boolean stop = m.owner.startsWith(PACKET + "StopTriggered");
            if ((stop || m.owner.endsWith("AnimTriggerPacket")) && m.desc.endsWith("Ljava/lang/String;Ljava/lang/String;)V")) {
                String text = "(Ljava/lang/String;)Ljava/lang/String;";
                if (stop) list.insertBefore(m,direct(HELP,"packetName",text));
                list.insertBefore(m,new InsnNode(SWAP));
                list.insertBefore(m,direct(HELP,"packetName",text));
                list.insertBefore(m,new InsnNode(SWAP));
            }
            if ((m.owner.equals(PACKET+"EntityAnimTriggerPacket") || m.owner.equals(PACKET+"StopTriggeredEntityAnimPacket")
                    || m.owner.equals(PACKET+"EntityDataSyncPacket")) && m.desc.startsWith("(IL")
                    && Type.getArgumentTypes(m.desc).length==3 && api.link(m.owner,m.name,"(IZ"+m.desc.substring(2))!=null) {
                list.insertBefore(m,new InsnNode(ICONST_0));
                list.insertBefore(m,new InsnNode(DUP_X2));
                list.insertBefore(m,new InsnNode(POP));
                m.desc = "(IZ"+m.desc.substring(2);
            }
        }
    }
    static void patch(Api api,ClassNode node,List<MethodNode> generated,Set<String> errors) {
        for (var method : node.methods) {
            bridge(api,node,method,generated);
            for (var insn : method.instructions.toArray()) {
                if (insn instanceof MethodInsnNode m) call(api,method,m,errors);
                else if (insn instanceof InvokeDynamicInsnNode indy) {
                    for (int k=0;k<indy.bsmArgs.length;k++) if (indy.bsmArgs[k] instanceof Handle h) indy.bsmArgs[k]=handle(h);
                } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Handle h) ldc.cst=handle(h);
            }
        }
    }
}

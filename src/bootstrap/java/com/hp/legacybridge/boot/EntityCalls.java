package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static com.hp.legacybridge.boot.Calls.*;
import static org.objectweb.asm.Opcodes.*;

/** 为实体构造、同步字段、出生包和类别匹配对应的原生调用。 */
final class EntityCalls {
    static final String KINDS = LIB + "entity/LegacyKinds";
    static final String STATE = LIB + "entity/EntityState";
    static final String PLACEMENT = MC + "world/entity/SpawnPlacementType";
    static final String PLACEMENTS = MC + "world/entity/SpawnPlacements";
    private static final String DATA = MC + "network/syncher/SynchedEntityData";
    private static final String BUILDER = DATA + "$Builder";
    private static final String TRACKER = MC + "server/level/ServerEntity";
    private static final String SPAWN = MC + "network/protocol/game/ClientboundAddEntityPacket";
    private static final String FACTORY = ENTITY + "Type$EntityFactory";
    private static final String LIVING = MC + "world/entity/LivingEntity";
    private static final String KIND = "()L" + KINDS + ";";
    private static final String PACKET = "()L" + MC + "network/protocol/Packet;";
    private final Api api;
    private final Names names;
    private final Map<String,String> constants = new HashMap<>();
    EntityCalls(Api api, Names names) { this.api = api; this.names = names; }

    void inspect(ClassReader reader, Api.Shape declaration) {
        if (!declaration.entries().containsKey("getMobType" + KIND)) return;
        ClassNode node = new ClassNode();
        reader.accept(node,ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        for (var method : node.methods) {
            if (!api.rename(method.name).equals("getMobType") || !method.desc.equals("()L" + MC + "world/entity/MobType;")) continue;
            var ops = new ArrayList<AbstractInsnNode>();
            for (var op : method.instructions) if (op.getOpcode() >= 0) ops.add(op);
            if (ops.size() == 2 && ops.getFirst() instanceof FieldInsnNode constant && constant.getOpcode() == GETSTATIC
                    && constant.owner.equals(MC + "world/entity/MobType") && ops.getLast().getOpcode() == ARETURN)
                constants.put(node.name,api.rename(constant.name));
        }
    }
    private String constant(String owner) {
        for (int i=0;i<64 && owner!=null;i++) {
            if (constants.containsKey(owner)) return constants.get(owner);
            var shape = api.type(owner);
            if (shape == null || shape.entries().containsKey("getMobType" + KIND) || shape.parents().isEmpty()) break;
            owner = shape.parents().getFirst();
        }
        return null;
    }
    private void factory(InsnList list, InvokeDynamicInsnNode indy) {
        if (constants.isEmpty() || !indy.desc.endsWith(")L" + FACTORY + ";") || indy.bsmArgs.length < 2
                || !(indy.bsmArgs[1] instanceof Handle impl)) return;
        String owner = impl.getTag() == H_NEWINVOKESPECIAL ? impl.getOwner() : Type.getReturnType(impl.getDesc()).getInternalName();
        String kind = constant(owner);
        if (kind == null || kind.equals("UNDEFINED")) return;
        names.features.add("EntityKinds");
        var extra = new InsnList();
        extra.add(new FieldInsnNode(GETSTATIC,KINDS,kind,"L" + KINDS + ";"));
        extra.add(direct(KINDS,"track","(L" + FACTORY + ";L" + KINDS + ";)L" + FACTORY + ";"));
        list.insert(indy,extra);
    }
    private static String context(String name, String desc) {
        if (name.equals("defineSynchedData") && desc.equals("()V")) return BUILDER;
        if (name.equals("getAddEntityPacket") && desc.equals(PACKET)) return TRACKER;
        return null;
    }
    private boolean helper(MethodInsnNode m) {
        String desc = m.getOpcode() == INVOKESTATIC ? m.desc : withReceiver(m.owner,m.desc);
        if (api.link(STATE,m.name,desc) == null) return false;
        redirect(m,STATE,m.name,desc);
        return true;
    }
    void patch(MethodNode body,Set<String> errors) {
        var list = body.instructions;
        Deque<TypeInsnNode> allocations = new ArrayDeque<>();
        for (var insn : list.toArray()) {
            if (insn instanceof FieldInsnNode f && f.getOpcode() == GETSTATIC && f.owner.equals(PLACEMENT)) {
                f.owner = MC + "world/entity/SpawnPlacementTypes";
            } else if (insn instanceof InvokeDynamicInsnNode indy) factory(list,indy);
            else if (insn instanceof TypeInsnNode create && create.getOpcode()==NEW && create.desc.equals(SPAWN)) allocations.push(create);
            else if (insn instanceof MethodInsnNode call) {
                if (call.owner.equals(DATA) && call.name.equals("define") || call.owner.equals(PLACEMENT)) {
                    if (helper(call)) continue;
                }
                if (call.owner.equals(PLACEMENTS) && call.name.equals("register") && helper(call)) {
                    names.features.add("Placement");
                    continue;
                }
                if (call.owner.equals(SPAWN) && call.name.equals("<init>") && !allocations.isEmpty()) {
                    var create = allocations.pop();
                    String desc = call.desc.substring(0,call.desc.length()-1) + "L" + SPAWN + ";";
                    if (api.link(STATE,"packet",desc) != null) {
                        Calls.removeAllocation(list,create,errors);
                        redirect(call,STATE,"packet",desc);
                    }
                    continue;
                }
                if (call.name.equals("getMobType") && call.desc.equals(KIND) && api.inherits(call.owner,LIVING)
                        && api.link(call.owner,call.name,call.desc) == null) {
                    redirect(call,KINDS,call.getOpcode() == INVOKESPECIAL ? "nativeKind" : "getMobType",withReceiver(LIVING,call.desc));
                    continue;
                }
                String ctx = context(call.name,call.desc);
                if (ctx == null || !api.inherits(call.owner,ENTITY) || api.link(call.owner,call.name,call.desc) != null) continue;
                String next = withReceiver(ctx,call.desc);
                if (api.link(call.owner,call.name,next) == null) continue;
                list.insertBefore(call,direct(STATE,ctx.equals(BUILDER) ? "builder" : "tracker","()L" + ctx + ";"));
                call.desc = next;
            }
        }
    }
    boolean forward(ClassNode owner, MethodNode old, Collection<MethodNode> generated) {
        if ((old.access & (ACC_PRIVATE | ACC_STATIC)) != 0) return false;
        if (old.name.equals("getMobType") && old.desc.equals(KIND) && api.inherits(owner.name,LIVING)) {
            if (!owner.interfaces.contains(KINDS + "$Provider")) owner.interfaces.add(KINDS + "$Provider");
            return true;
        }
        String ctx = context(old.name,old.desc);
        if (ctx == null || !api.inherits(owner.name,ENTITY)) return false;
        String desc = withReceiver(ctx,old.desc);
        if (owner.methods.stream().anyMatch(n -> n.name.equals(old.name) && n.desc.equals(desc))) return true;
        var fn = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE,old.name,desc,null,null);
        var code = fn.instructions;
        var begin = new LabelNode();
        var end = new LabelNode();
        var error = new LabelNode();
        String param = "L" + ctx + ";";
        code.add(new VarInsnNode(ALOAD,1));
        code.add(direct(STATE,"enter","(" + param + ")" + param));
        code.add(new VarInsnNode(ASTORE,2));
        code.add(begin);
        code.add(new VarInsnNode(ALOAD,0));
        code.add(new MethodInsnNode(INVOKEVIRTUAL,owner.name,old.name,old.desc,false));
        code.add(end);
        code.add(new VarInsnNode(ALOAD,2));
        code.add(direct(STATE,"leave","(" + param + ")V"));
        code.add(new InsnNode(ctx.equals(BUILDER) ? RETURN : ARETURN));
        code.add(error);
        code.add(new FrameNode(F_NEW,3,new Object[]{owner.name,ctx,ctx},1,new Object[]{"java/lang/Throwable"}));
        code.add(new VarInsnNode(ALOAD,2));
        code.add(direct(STATE,"leave","(" + param + ")V"));
        code.add(new InsnNode(ATHROW));
        fn.tryCatchBlocks.add(new TryCatchBlockNode(begin,end,error,null));
        generated.add(fn);
        return true;
    }
}
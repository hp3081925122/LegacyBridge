package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;

/** 只重写签名明确且有对应实现的调用。方法引用和直接调用共享相同规则。 */
final class Calls {
    static final String SCREEN = MC + "client/gui/screens/Screen";
    static final String EDIT = MC + "client/gui/components/EditBox";
    static final String GUI_EVENT = MC + "client/gui/components/events/GuiEventListener";
    static final String RESULT = "com/mojang/serialization/DataResult";
    static final String CTX = ITEM + "$TooltipContext";
    static final String OLD_TIP = "(L" + STACK + ";L" + LEVEL + ";Ljava/util/List;L" + MC + "world/item/TooltipFlag;)V";
    static final String NEW_TIP = OLD_TIP.replace(LEVEL + ";", CTX + ";");
    static final String USE = "(L" + STATE + ";L" + LEVEL + ";L" + MC + "core/BlockPos;L" + PLAYER
            + ";L" + MC + "world/InteractionHand;L" + MC + "world/phys/BlockHitResult;)L" + MC + "world/InteractionResult;";
    static final String NEW_USE = "(L" + STACK + ";" + USE.substring(1).replace("world/InteractionResult;", "world/ItemInteractionResult;");
    static final String FOOD = MC + "world/food/FoodProperties";
    static final String PATH = "(L" + STATE + ";L" + MC + "world/level/BlockGetter;L" + MC
            + "core/BlockPos;L" + MC + "world/level/pathfinder/PathComputationType;)Z";
    static final String PATH_NOW = "(L" + STATE + ";L" + MC + "world/level/pathfinder/PathComputationType;)Z";
    static final String PROPS = "L" + BEHAVIOR + "$Properties;";
    private final ValueCalls values;
    private final Api api;
    private final Set<String> errors;
    Calls(Api api, Set<String> errors) { this.api = api; this.values = new ValueCalls(api); this.errors = errors; }
    static MethodInsnNode direct(String owner, String name, String desc) {
        return new MethodInsnNode(INVOKESTATIC, owner, name, desc, false);
    }
    static void redirect(MethodInsnNode m, String owner, String name, String desc) {
        m.setOpcode(INVOKESTATIC);
        m.owner = owner; m.name = name; m.desc = desc; m.itf = false;
    }
    static String withReceiver(String owner, String desc) { return "(L" + owner + ";" + desc.substring(1); }
    private boolean helper(MethodInsnNode m, String group, String receiver) {
        String desc = m.getOpcode() == INVOKESTATIC ? m.desc : withReceiver(receiver, m.desc);
        String owner = LIB + group;
        var found = api.link(owner, m.name, desc);
        if (found == null || !found.isStatic()) return false;
        redirect(m, owner, m.name, desc);
        return true;
    }
    private boolean registry(FieldInsnNode f) {
        if (!f.owner.equals(BUILTIN) && !f.owner.equals(KEYS)) return false;
        if (api.link(f.owner, f.name, f.desc) != null) return true;
        boolean keys = f.owner.equals(KEYS);
        String neo = NF + "registries/NeoForgeRegistries" + (keys ? "$Keys" : "");
        String normal = registryName(f.name, keys);
        for (String target : List.of(f.owner, neo)) {
            var info = api.type(target);
            if (info == null) continue;
            String expected = (target.equals(neo) ? f.name : normal) + ":";
            for (var symbol : info.entries().keySet()) {
                if (!symbol.startsWith(expected)) continue;
                String desc = symbol.substring(expected.length());
                if (!desc.startsWith("L") || !f.desc.startsWith("L")) continue;
                if (!api.inherits(Type.getType(desc).getInternalName(), Type.getType(f.desc).getInternalName())) continue;
                f.owner = target;
                f.name = expected.substring(0, expected.length() - 1);
                f.desc = desc;
                return true;
            }
        }
        return false;
    }
    private void field(InsnList list, FieldInsnNode f) {
        if (values.field(list,f)) return;
        if (f.getOpcode() == GETSTATIC && (f.name.equals("BASE_ATTACK_DAMAGE_UUID") || f.name.equals("BASE_ATTACK_SPEED_UUID"))
                && api.inherits(f.owner,ITEM) && api.link(f.owner,f.name,f.desc) == null) f.owner = LIB + "Modifiers";
        if (f.getOpcode() == GETSTATIC && registry(f)) return;
        if (f.getOpcode() == GETSTATIC && f.name.equals("BACKGROUND_LOCATION") && api.inherits(f.owner,SCREEN)
                && api.link(f.owner,f.name,f.desc) == null) f.owner = LIB + "ui/Widgets";
        if (f.getOpcode() != GETFIELD) return;
        String owner = f.owner;
        if (owner.startsWith(TICK) || owner.equals(CLIENT) || owner.equals(RENDER)
                || owner.equals(NF + "event/TickEvent")) {
            MethodInsnNode read = switch (f.name) {
                case "phase", "type", "side" -> direct(LIB + "Ticks", f.name, "(L" + EVENT + ";)" + f.desc);
                case "player" -> new MethodInsnNode(INVOKEVIRTUAL, owner, "getEntity", "()L" + PLAYER + ";", false);
                case "level" -> new MethodInsnNode(INVOKEVIRTUAL, owner, "getLevel", "()L" + LEVEL + ";", false);
                case "renderTickTime" -> direct(LIB + "ClientTicks", "partial", "(L" + RENDER + ";)F");
                default -> null;
            };
            if (read != null) list.set(f, read);
        }
    }
    private void method(MethodInsnNode m) {
        String owner = m.owner;
        if (owner.equals(MODIFIER) && m.name.equals("<init>") && !m.desc.startsWith("(L" + ID + ";")) {
            redirect(m, LIB + "Modifiers", "make", m.desc.substring(0, m.desc.length()-1) + "L" + MODIFIER + ";");
            return;
        }
        if ((owner.equals(MODIFIER) || owner.equals(OPERATION) || owner.equals(ATTR + "AttributeInstance"))
                && helper(m,"Modifiers",owner)) return;
        if ((owner.equals(FOOD) || owner.equals(FOOD + "$Builder")) && helper(m,"References",owner)) return;
        if (owner.equals(RESULT)) {
            if (helper(m,"Game",RESULT)) return;
            m.itf = true;
            if (m.getOpcode() == INVOKEVIRTUAL) m.setOpcode(INVOKEINTERFACE);
        }
        if (m.name.startsWith("moveCursor") && api.inherits(owner, EDIT) && helper(m,"ui/Widgets",EDIT)) return;
        if (m.name.equals("renderDirtBackground") && api.inherits(owner, SCREEN) && helper(m,"ui/Widgets",SCREEN)) return;
        if (owner.equals(ID) && m.name.equals("<init>")) {
            if (m.desc.equals("(Ljava/lang/String;)V")) redirect(m, ID, "parse", "(Ljava/lang/String;)L" + ID + ";");
            else if (m.desc.equals("(Ljava/lang/String;Ljava/lang/String;)V"))
                redirect(m, ID, "fromNamespaceAndPath", "(Ljava/lang/String;Ljava/lang/String;)L" + ID + ";");
            return;
        }
        if (owner.equals(BEHAVIOR + "$Properties") && m.name.equals("copy")) m.name = "ofFullCopy";
        if (owner.equals(MOD_CONTEXT) || owner.equals(BUS)) {
            if (helper(m, "Loading", owner)) return;
        }
        if (owner.equals(DH) || owner.equals(REG)) {
            if (helper(m, "Holders", owner)) return;
        }
        if ((m.name.equals("isCanceled") || m.name.equals("isCancelable") || m.name.equals("setCanceled"))
                && api.inherits(owner, EVENT) && helper(m, "Loading", EVENT)) return;
        if (owner.equals(MC + "network/FriendlyByteBuf")) {
            if (helper(m, "net/Buffers", owner)) return;
            String fixed = m.desc.replace("L" + LIB + "net/Buffers$Reader;", "L" + MC + "network/codec/StreamDecoder;")
                    .replace("L" + LIB + "net/Buffers$Writer;", "L" + MC + "network/codec/StreamEncoder;");
            if (!fixed.equals(m.desc) && api.link(owner, m.name, fixed) != null) m.desc = fixed;
        }
        if (owner.equals(ID) && helper(m, "Game", ID)) return;
        if (owner.equals(STACK) && (helper(m, "Stacks", STACK) || helper(m,"LegacyItems",STACK))) return;
        if (owner.equals(MC + "world/ContainerHelper") && helper(m, "LegacyItems",owner)) return;
        if (m.name.equals("broadcastBreakEvent") && api.inherits(owner,MC + "world/entity/LivingEntity")
                && helper(m,"LegacyItems",MC + "world/entity/LivingEntity")) return;
        if (owner.equals(ITEM) && helper(m, "Game", ITEM)) return;
        if ((m.name.equals("getValues") || m.desc.startsWith("(L" + MC + "world/level/block/state/properties/Property;"))
                && api.inherits(owner,MC + "world/level/block/state/StateHolder")
                && helper(m,"Game",MC + "world/level/block/state/StateHolder")) return;
        if (owner.equals(STATE) && helper(m, "Game", STATE)) return;
        if (owner.equals(MC + "world/item/Item$Properties") && helper(m, "Game", owner)) return;
    }
    private Handle handle(Handle h) {
        if (h.getTag() <= H_PUTSTATIC) {
            var f = new FieldInsnNode(GETSTATIC, h.getOwner(), h.getName(), h.getDesc());
            registry(f);
            return new Handle(h.getTag(), f.owner, f.name, f.desc, h.isInterface());
        }
        int opcode = switch (h.getTag()) {
            case H_INVOKEINTERFACE -> INVOKEINTERFACE;
            case H_INVOKESTATIC -> INVOKESTATIC;
            case H_INVOKEVIRTUAL -> INVOKEVIRTUAL;
            default -> INVOKESPECIAL;
        };
        var m = new MethodInsnNode(opcode, h.getOwner(), h.getName(), h.getDesc(), h.isInterface());
        method(m);
        int tag = switch (m.getOpcode()) {
            case INVOKESTATIC -> H_INVOKESTATIC;
            case INVOKEINTERFACE -> H_INVOKEINTERFACE;
            case INVOKEVIRTUAL -> H_INVOKEVIRTUAL;
            default -> h.getTag();
        };
        return new Handle(tag, m.owner, m.name, m.desc, m.itf);
    }
    private static AbstractInsnNode nextCode(AbstractInsnNode node) {
        do { node = node.getNext(); } while (node != null && node.getOpcode() < 0);
        return node;
    }
    private void allocation(InsnList insns, TypeInsnNode created) {
        var dup = nextCode(created);
        if (dup == null || dup.getOpcode() != DUP) {
            errors.add("Unsupported allocation pattern " + created.desc);
            return;
        }
        // 删除未初始化引用时同步删除栈帧里的同一分配标签。其余帧由原编译器保留。
        for (var prev = created.getPrevious(); prev != null && prev.getOpcode() < 0; prev = prev.getPrevious()) {
            if (!(prev instanceof LabelNode label)) continue;
            for (var node : insns) if (node instanceof FrameNode frame) {
                if (frame.stack != null) frame.stack.removeIf(v -> v == label);
                if (frame.local != null && frame.local.contains(label)) errors.add("Uninitialized local " + created.desc);
            }
        }
        insns.remove(dup);
        insns.remove(created);
    }
    private static void convertTipCall(MethodNode method, MethodInsnNode call) {
        // 用局部变量保存最后两个参数，保留原来对父类 tooltip 的调用和顺序。
        var before = new InsnList();
        int local = method.maxLocals;
        method.maxLocals += 2;
        before.add(new VarInsnNode(ASTORE, local));
        before.add(new VarInsnNode(ASTORE, local + 1));
        before.add(new MethodInsnNode(INVOKESTATIC, CTX, "of", "(L" + LEVEL + ";)L" + CTX + ";", true));
        before.add(new VarInsnNode(ALOAD, local + 1));
        before.add(new VarInsnNode(ALOAD, local));
        method.instructions.insertBefore(call, before);
        call.desc = NEW_TIP;
    }
    private static boolean mutatesTag(MethodInsnNode call) {
        if (call.getOpcode() == INVOKESTATIC) return false;
        if (call.owner.equals(TAG)) return call.name.startsWith("put") || call.name.equals("merge") || call.name.equals("remove");
        if (!call.owner.equals(MC + "nbt/ListTag") && !call.owner.equals(MC + "nbt/CollectionTag")) return false;
        return switch (call.name) {
            case "add", "addTag", "addAll", "set", "setTag", "remove", "removeAll", "removeIf", "clear", "retainAll" -> true;
            default -> false;
        };
    }
    private static void observeWrite(MethodNode body, MethodInsnNode m, int start) {
        var stack = new InsnList();
        var args = Type.getArgumentTypes(m.desc);
        int[] slots = new int[args.length];
        int next = start + 1;
        for (int i = args.length - 1; i >= 0; i--) {
            slots[i] = next;
            stack.add(new VarInsnNode(args[i].getOpcode(ISTORE), next));
            next += args[i].getSize();
        }
        stack.add(new InsnNode(DUP));
        stack.add(new VarInsnNode(ASTORE, start));
        for (int i = 0; i < args.length; i++) stack.add(new VarInsnNode(args[i].getOpcode(ILOAD), slots[i]));
        body.instructions.insertBefore(m, stack);
        InsnList after = new InsnList();
        after.add(new VarInsnNode(ALOAD, start));
        after.add(direct(LIB + "Stacks", "changed", "(L" + MC + "nbt/Tag;)V"));
        body.instructions.insert(m, after);
        body.maxLocals = Math.max(body.maxLocals, next);
    }
    static final String DESTROY = "(L" + LEVEL + ";L" + MC + "core/BlockPos;L" + STATE + ";L" + PLAYER + ";)V";
    static final String NEW_DESTROY = DESTROY.substring(0, DESTROY.length() - 1) + "L" + STATE + ";";
    void patch(MethodNode body) {
        int scratch = body.maxLocals;
        InsnList list = body.instructions;
        for (var node : list.toArray()) {
            if (node instanceof FieldInsnNode f) field(list, f);
            else if (node instanceof MethodInsnNode m) {
                if (m.name.equals("appendHoverText") && m.desc.equals(OLD_TIP) && (m.owner.equals(ITEM) || m.owner.equals(BLOCK)
                        || (tracked(m.owner) && api.link(m.owner, m.name, NEW_TIP) != null))) convertTipCall(body, m);
                if (m.name.equals("mouseScrolled") && m.desc.equals("(DDD)Z") && api.inherits(m.owner, GUI_EVENT)
                        && api.link(m.owner,m.name,m.desc) == null) {
                    // 纵向滚轮值位于最后，补上横向零增量。
                    list.insertBefore(m, new InsnNode(DCONST_0));
                    list.insertBefore(m, new InsnNode(DUP2_X2));
                    list.insertBefore(m, new InsnNode(POP2));
                    m.desc = "(DDDD)Z";
                }
                if (mutatesTag(m)) observeWrite(body, m, scratch);
                if (m.name.equals("playerWillDestroy") && m.desc.equals(DESTROY) && tracked(m.owner)
                        && api.link(m.owner, m.name, NEW_DESTROY) != null) {
                    m.desc = NEW_DESTROY;
                    list.insert(m, new InsnNode(POP));
                }
                if (m.name.equals("use") && m.desc.equals(USE) && m.getOpcode() == INVOKESPECIAL
                        && (m.owner.equals(BLOCK) || m.owner.equals(BEHAVIOR))) {
                    redirect(m, LIB + "Game", "useBase", withReceiver(BEHAVIOR, m.desc));
                }
                if (m.name.equals("<init>") && m.owner.startsWith(MC + "world/level/block/") && m.desc.startsWith("(" + PROPS)
                        && m.desc.endsWith(";)V") && api.link(m.owner,m.name,m.desc) == null) {
                    String swapped = "(" + m.desc.substring(1 + PROPS.length(), m.desc.length()-2) + PROPS + ")V";
                    if (Type.getArgumentCount(m.desc) == 2 && api.link(m.owner,m.name,swapped) != null) {
                        list.insertBefore(m, new InsnNode(SWAP));
                        m.desc = swapped;
                    }
                }
                if (m.name.equals("isPathfindable") && tracked(m.owner) && api.link(m.owner,m.name,m.desc) == null) {
                    if (m.desc.equals(PATH) && api.link(m.owner,m.name,PATH_NOW) != null) {
                        ValueCalls.reorder(body,m,0,3);
                        m.desc = PATH_NOW;
                    } else if (m.desc.equals(PATH.replace("L" + STATE + ";","")) && api.link(m.owner,m.name,PATH_NOW.replace("L" + STATE + ";","")) != null) {
                        ValueCalls.reorder(body,m,2);
                        m.desc = PATH_NOW.replace("L" + STATE + ";","");
                    }
                }
                method(m);
                values.adjust(body,m);
            } else if (node instanceof TypeInsnNode type && type.getOpcode() == NEW && (type.desc.equals(ID) || type.desc.equals(MODIFIER))) {
                allocation(list, type);
            } else if (node instanceof InvokeDynamicInsnNode indy) {
                indy.bsm = handle(indy.bsm);
                for (int i = 0; i < indy.bsmArgs.length; i++) if (indy.bsmArgs[i] instanceof Handle h) indy.bsmArgs[i] = handle(h);
            } else if (node instanceof LdcInsnNode ldc && ldc.cst instanceof Handle h) ldc.cst = handle(h);
        }
    }
    void splitTick(ClassNode type, MethodNode old, Collection<MethodNode> methods) {
        if (old.visibleAnnotations == null || !old.desc.endsWith(")V")) return;
        var args = Type.getArgumentTypes(old.desc);
        if (args.length != 1 || args[0].getSort() != Type.OBJECT) return;
        var event = args[0].getInternalName();
        if (!(event.equals(TICK + "PlayerTickEvent") || event.equals(TICK + "ServerTickEvent")
                || event.equals(TICK + "LevelTickEvent") || event.equals(CLIENT) || event.equals(RENDER))) return;
        var sub = old.visibleAnnotations.stream().filter(a -> a.desc.equals("L" + SUBSCRIBE + ";")).findFirst().orElse(null);
        if (sub == null) return;
        old.visibleAnnotations.remove(sub);
        boolean stat = (old.access & ACC_STATIC) != 0;
        for (String phase : List.of("Pre","Post")) {
            var method = new MethodNode(ACC_PUBLIC | (old.access & ACC_STATIC), "legacybridge$" + old.name + "$" + phase,
                    "(L" + event + "$" + phase + ";)V", null, null);
            method.visibleAnnotations = new ArrayList<>(List.of(sub));
            if (!stat) method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new VarInsnNode(ALOAD, stat ? 0 : 1));
            method.instructions.add(new MethodInsnNode(stat ? INVOKESTATIC : INVOKEVIRTUAL, type.name, old.name, old.desc, false));
            method.instructions.add(new InsnNode(RETURN));
            methods.add(method);
        }
    }
    boolean forward(ClassNode type, MethodNode old, Collection<MethodNode> methods) {
        if ((old.access & (ACC_PRIVATE | ACC_STATIC)) != 0) return false;
        if (old.name.equals("isPathfindable") && old.desc.equals(PATH) && api.inherits(type.name, BLOCK)) {
            // 新入口没有世界和位置。只有确认原方法不使用这两个值时才能复用。
            for (var insn : old.instructions) if (insn instanceof VarInsnNode var && var.getOpcode() == ALOAD
                    && (var.var == 2 || var.var == 3)) return false;
            var method = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, old.name, PATH_NOW, null, null);
            var list = method.instructions;
            list.add(new VarInsnNode(ALOAD, 0));
            list.add(new VarInsnNode(ALOAD, 1));
            list.add(new InsnNode(ACONST_NULL));
            list.add(new InsnNode(ACONST_NULL));
            list.add(new VarInsnNode(ALOAD, 2));
            list.add(new MethodInsnNode(INVOKEVIRTUAL, type.name, old.name, old.desc, false));
            list.add(new InsnNode(IRETURN));
            methods.add(method);
            return true;
        }
        if (old.name.equals("mouseScrolled") && old.desc.equals("(DDD)Z") && api.inherits(type.name, GUI_EVENT)) {
            var method = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, old.name, "(DDDD)Z", null, null);
            var list = method.instructions;
            list.add(new VarInsnNode(ALOAD, 0));
            for (int i : new int[]{1,3,7}) list.add(new VarInsnNode(DLOAD, i));
            list.add(new MethodInsnNode(INVOKEVIRTUAL, type.name, old.name, old.desc, false));
            list.add(new InsnNode(IRETURN));
            methods.add(method);
            return true;
        }
        if (old.name.equals("appendHoverText") && old.desc.equals(OLD_TIP) &&
                (api.inherits(type.name, ITEM) || api.inherits(type.name, BLOCK))) {
            var method = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, old.name, NEW_TIP, null, null);
            var list = method.instructions;
            for (int i = 0; i <= 2; i++) list.add(new VarInsnNode(ALOAD, i));
            list.add(new MethodInsnNode(INVOKEINTERFACE, CTX, "level", "()L" + LEVEL + ";", true));
            list.add(new VarInsnNode(ALOAD, 3));
            list.add(new VarInsnNode(ALOAD, 4));
            list.add(new MethodInsnNode(INVOKEVIRTUAL, type.name, old.name, old.desc, false));
            list.add(new InsnNode(RETURN));
            methods.add(method);
            return true;
        }
        if (old.name.equals("playerWillDestroy") && old.desc.equals(DESTROY) && api.inherits(type.name, BLOCK)) {
            var method = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, "playerWillDestroy", NEW_DESTROY, null, null);
            var list = method.instructions;
            for (int i = 0; i <= 4; i++) list.add(new VarInsnNode(ALOAD, i));
            list.add(new MethodInsnNode(INVOKEVIRTUAL, type.name, old.name, old.desc, false));
            list.add(new VarInsnNode(ALOAD, 3));
            list.add(new InsnNode(ARETURN));
            methods.add(method);
            return true;
        }
        if (old.name.equals("use") && old.desc.equals(USE) && api.inherits(type.name, BLOCK)) {
            var method = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, "useItemOn", NEW_USE, null, null);
            var list = method.instructions;
            list.add(new VarInsnNode(ALOAD, 0));
            for (int i = 2; i <= 7; i++) list.add(new VarInsnNode(ALOAD, i));
            list.add(new MethodInsnNode(INVOKEVIRTUAL, type.name, old.name, old.desc, false));
            list.add(direct(LIB + "Game", "asItemResult", "(L" + MC + "world/InteractionResult;)L" + MC + "world/ItemInteractionResult;"));
            list.add(new InsnNode(ARETURN));
            methods.add(method);
            return true;
        }
        return false;
    }
}
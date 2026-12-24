package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;

/** 只重写签名明确且有对应实现的调用。方法引用和直接调用共享相同规则。 */
final class Calls {
    private static final String DIMENSIONS = MC + "world/entity/EntityDimensions";
    private static final String SELECTOR = MC + "commands/arguments/selector/EntitySelectorParser";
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
    private final RenderCalls render;
    private final LookupCalls lookups;
    private final ValueCalls values;
    private final Api api;
    private final Set<String> errors;
    Calls(Api api, Set<String> errors) { this.api = api; this.render = new RenderCalls(api); this.values = new ValueCalls(api); this.lookups = new LookupCalls(api); this.errors = errors; }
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
        boolean keys = f.owner.equals(KEYS);
        if (!keys && (f.desc.equals("L"+REG+";") || f.desc.equals("L"+MC+"core/DefaultedRegistry;"))) {
            String name = registryName(f.name, false);
            if (name.equals("ENCHANTMENT") || name.equals("PAINTING_VARIANT") || name.equals("BANNER_PATTERN") || name.equals("POTION")) {
                f.owner = LIB+"RegistryViews";
                f.name = name;
                f.desc = "L"+MC+"core/"+(name.equals("POTION") || name.equals("PAINTING_VARIANT") ? "DefaultedRegistry" : "Registry")+";";
                return true;
            }
        }
        if (api.link(f.owner, f.name, f.desc) != null) return true;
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
    private boolean connection(String owner, String name, String desc) {
        return name.equals("connection") && desc.equals("L" + MC + "network/Connection;")
                && api.inherits(owner,MC + "server/network/ServerCommonPacketListenerImpl");
    }
    private void field(InsnList list, FieldInsnNode f) {
        if (f.getOpcode() == GETFIELD && connection(f.owner,f.name,f.desc)) {
            list.set(f,new MethodInsnNode(INVOKEVIRTUAL,f.owner,"getConnection","()" + f.desc,false));
            return;
        }
        if (f.owner.equals(DIMENSIONS) && f.getOpcode() == GETFIELD && (f.name.equals("width") || f.name.equals("height") || f.name.equals("fixed"))) {
            list.set(f,new MethodInsnNode(INVOKEVIRTUAL,f.owner,f.name,"()" + f.desc,false));
            return;
        }
        if (f.owner.equals(EffectCalls.POTION+"s") && f.name.equals("EMPTY") && f.desc.equals("L"+EffectCalls.POTION+";")) {
            f.owner=EffectCalls.TARGET;
            return;
        }
        if (WidgetCalls.field(api,list,f) || render.field(f) || values.field(list,f)) return;
        if (f.owner.equals(MC + "client/Options") && f.name.equals("renderDebug") && f.desc.equals("Z")) {
            list.set(f,direct(LIB + "ui/Layers","debug","(L" + f.owner + ";" + (f.getOpcode()==GETFIELD ? ")Z" : "Z)V")));
            return;
        }
        if (f.owner.equals(MC + "network/chat/Style") && f.name.equals("FORMATTING_CODEC")) f.owner = LIB + "MigrationApi";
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
        if (m.name.equals("<init>")) RecipeCalls.constructor(m);
        if ((owner.equals(MC+"server/MinecraftServer") || owner.equals(LootCalls.LOOT+"LootContext")
                || owner.equals(LootCalls.LOOT+"LootContext$Builder") || owner.equals(LootCalls.LOOT+"LootContext$EntityTarget")
                || owner.equals(LootCalls.BUILT)) && helper(m,"LegacyTables",owner)) return;
        if ((owner.equals(NF+"common/CommonHooks") || owner.equals(NF+"event/entity/living/LivingDropsEvent")
                || owner.equals(LootCalls.LOOT+"LootContext")) && helper(m,"event/Looting",owner)) return;
        if (owner.equals(MC+"commands/Commands") && helper(m,"LegacyCommands",owner)) return;
        if ((owner.equals(ENTITY+"Type") || owner.equals(ENTITY+"Type$Builder")) && helper(m,"entity/SpawnFactories",owner)) return;
        if (owner.equals(LIB+"net/Buffers") && m.name.equals("getEntitySpawningPacket") && helper(m,"entity/EntityState",owner)) return;
        if ((owner.startsWith(MC+"advancements/") || owner.equals(MC+"server/ServerAdvancementManager") || owner.equals(MC+"server/PlayerAdvancements"))
                && helper(m,"LegacyProgress",owner)) return;
        if (owner.equals(MC+"client/multiplayer/ClientAdvancements") && m.name.equals("getAdvancements")
                && m.desc.equals("()L"+MC+"advancements/AdvancementTree;")) {
            m.name="getTree";
            return;
        }
        if (m.name.equals("setSecondsOnFire") && api.inherits(owner,ENTITY) && helper(m,"LegacyContent",ENTITY)) return;
        if ((owner.equals(MC+"world/level/levelgen/structure/templatesystem/StructurePlaceSettings")
                || owner.equals(MC+"world/entity/decoration/ItemFrame") || owner.equals(MC+"world/item/trading/MerchantOffer"))
                && helper(m,"LegacyContent",owner)) return;
        if (WidgetCalls.method(api,m) || EffectCalls.redirect(api,m)) return;
        if (owner.equals(MC+"SharedConstants") && m.name.equals("filterText") && api.link(MC+"util/StringUtil",m.name,m.desc)!=null) {
            m.owner=MC+"util/StringUtil";
            return;
        }
        if (owner.equals(MC+"network/chat/TextColor") && helper(m,"MigrationApi",owner)) return;
        if (owner.equals(RecipeCalls.MANAGER) && helper(m,"recipe/LegacyRecipes",owner)) return;
        if (m.getOpcode()!=INVOKESPECIAL && (m.name.equals("getId") || m.name.equals("matches")
                || m.name.equals("assemble") || m.name.equals("getResultItem") || m.name.equals("getRemainingItems"))
                && api.inherits(owner,RecipeCalls.R) && helper(m,"recipe/LegacyRecipes",RecipeCalls.R)) return;
        if (m.name.equals("getMyRidingOffset") && api.inherits(owner,ENTITY) && helper(m,"MigrationApi",ENTITY)) return;
        if (owner.equals(DIMENSIONS) && m.name.equals("<init>") && m.desc.equals("(FFZ)V")) {
            redirect(m,LIB + "MigrationApi","dimensions","(FFZ)L" + DIMENSIONS + ";");
            return;
        }
        if ((owner.equals(MC + "client/Minecraft") || owner.equals(MC + "client/User")) && helper(m,"ui/Layers",owner)) return;
        if ((owner.equals(MC + "Util") || owner.equals(MC + "network/FriendlyByteBuf")
                || owner.equals(MC + "server/players/GameProfileCache") || owner.equals(MC + "world/level/StructureManager")
                || owner.equals(NF + "common/CommonHooks") || owner.equals(NF + "common/DeferredSpawnEggItem"))
                && helper(m,"MigrationApi",owner)) return;
        if (render.method(m)) return;
        if (owner.equals(MC + "client/gui/Gui") && helper(m,"ui/Layers",owner)) return;
        if (owner.startsWith(NF + "client/event/")) {
            String base = owner.contains("$") ? owner.substring(0,owner.indexOf('$')) : owner;
            if (helper(m,"ui/Layers",owner) || !owner.equals(base) && helper(m,"ui/Layers",base)) return;
        }
        if (m.name.equals("create") && (owner.equals(NF + "common/extensions/IMenuTypeExtension")
                || owner.equals(MC + "world/inventory/MenuType")) && helper(m,"net/Buffers",owner)) return;
        if (owner.equals(NF + "items/wrapper/SidedInvWrapper") && m.name.equals("create") && helper(m,"cap/CapabilitiesBridge",owner)) return;
        if ((m.name.equals("getResult") || m.name.equals("setResult")) && api.inherits(owner,EVENT)
                && (owner.equals(EVENT) || !tracked(owner) || owner.equals(NF + "event/village/VillageSiegeEvent") || owner.equals(NF + "event/entity/living/FinalizeSpawnEvent")
                    || owner.equals(NF + "event/entity/living/MobEffectEvent$Applicable")
                    || owner.startsWith(NF + "event/entity/living/MobSpawnEvent$"))
                && api.link(owner,m.name,m.desc) == null && helper(m,"event/EventResults",EVENT)) return;
        if (owner.equals(MC + "client/gui/screens/MenuScreens") && m.name.equals("register") && helper(m,"ui/Widgets",owner)) return;
        if ((owner.equals(NF+"common/ModConfigSpec") || owner.equals(NF+"common/ModConfigSpec$Builder"))
                && helper(m,"LegacyConfigs",owner)) return;
        if (owner.startsWith(NF + "common/ModConfigSpec$") && api.inherits(owner,NF + "common/ModConfigSpec$ConfigValue")
                && helper(m,"LegacyConfigs",NF + "common/ModConfigSpec$ConfigValue")) return;
        if (m.name.equals("setCustomName") && api.inherits(owner,MC + "world/level/block/entity/BaseContainerBlockEntity")
                && api.link(owner,m.name,m.desc) == null && helper(m,"MigrationApi",MC + "world/level/block/entity/BaseContainerBlockEntity")) return;
        if ((owner.equals(MC + "nbt/NbtUtils") || owner.equals(MC + "world/level/BaseSpawner")
                || owner.equals(NF + "event/entity/living/FinalizeSpawnEvent") || owner.equals(MC + "server/MinecraftServer")
                || owner.equals(BLOCK) || owner.equals(ITEM) || owner.equals(MC + "world/entity/EntityType"))
                && helper(m,"MigrationApi",owner)) return;
        if (owner.equals(NF + "capabilities/RegisterCapabilitiesEvent") && helper(m,"cap/CapabilityManager",owner)) return;
        if (owner.equals(BUS) && m.name.equals("addGenericListener") && helper(m,"cap/GenericListeners",owner)) return;
        if (owner.equals(NF + "event/EventHooks") && m.name.equals("gatherCapabilities") && helper(m,"cap/CapabilitiesBridge",owner)) return;
        if (owner.equals(MODIFIER) && m.name.equals("<init>") && !m.desc.startsWith("(L" + ID + ";")) {
            redirect(m, LIB + "Modifiers", "make", m.desc.substring(0, m.desc.length()-1) + "L" + MODIFIER + ";");
            return;
        }
        if ((owner.equals(MODIFIER) || owner.equals(OPERATION) || owner.equals(ATTR + "AttributeInstance"))
                && helper(m,"Modifiers",owner)) return;
        if ((owner.equals(FOOD) || owner.equals(FOOD + "$Builder")) && helper(m,"References",owner)) return;
        if (owner.equals(MC + "network/chat/Component$Serializer") && helper(m,"Lookups",owner)) return;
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
        if (owner.equals(MC + "world/level/storage/DimensionDataStorage") || owner.equals(MC + "nbt/NbtIo")) {
            if (helper(m,"Storage",owner)) return;
        }
        if (owner.equals(NF + "event/BuildCreativeModeTabContentsEvent") || owner.equals(NF + "registries/RegisterEvent$RegisterHelper")) {
            if (helper(m,"Loading",owner)) return;
        }
        if (owner.equals(MOD_CONTEXT) || owner.equals(BUS)) {
            if (helper(m, "Loading", owner)) return;
        }
        if (owner.equals(DH) || owner.equals(REG) || owner.equals(MC + "tags/TagKey")) {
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
        if (owner.equals(MC + "world/item/EnchantedBookItem") && m.name.equals("getEnchantments")
                && m.desc.equals("(L" + STACK + ";)L" + MC + "nbt/ListTag;")) {
            redirect(m,LIB + "EnchantmentsCompat","bookEnchantments",m.desc);
            return;
        }
        if ((owner.equals(ENCH + "Helper") || owner.equals(STACK)) && helper(m,"EnchantmentsCompat",owner)) return;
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
        if (h.getTag() == H_GETFIELD && connection(h.getOwner(),h.getName(),h.getDesc()))
            return new Handle(H_INVOKEVIRTUAL, h.getOwner(), "getConnection", "()" + h.getDesc(), false);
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
    static void removeAllocation(InsnList insns, TypeInsnNode created, Set<String> errors) {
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
                EffectCalls.tick(api,list,m);
                if (m.owner.equals(MC+"server/level/ServerPlayer") && m.name.equals("<init>")
                        && m.desc.equals("(L"+MC+"server/MinecraftServer;L"+MC+"server/level/ServerLevel;Lcom/mojang/authlib/GameProfile;)V")) {
                    String info=MC+"server/level/ClientInformation";
                    list.insertBefore(m,direct(info,"createDefault","()L"+info+";"));
                    m.desc=m.desc.substring(0,m.desc.length()-2)+"L"+info+";)V";
                }
                if (m.owner.equals(MC+"world/phys/AABB") && m.name.equals("<init>") && m.desc.equals("(L"+MC+"core/BlockPos;L"+MC+"core/BlockPos;)V")) {
                    String vec=MC+"world/phys/Vec3";
                    for (int pass=0;pass<2;pass++) {
                        list.insertBefore(m,direct(vec,"atLowerCornerOf","(L"+MC+"core/Vec3i;)L"+vec+";"));
                        list.insertBefore(m,new InsnNode(SWAP));
                    }
                    m.desc="(L"+vec+";L"+vec+";)V";
                }
                if (m.owner.equals(SELECTOR) && m.name.equals("<init>") && m.desc.equals("(Lcom/mojang/brigadier/StringReader;)V")) {
                    list.insertBefore(m,new InsnNode(ICONST_1));
                    m.desc = "(Lcom/mojang/brigadier/StringReader;Z)V";
                }
                if (m.name.equals("appendHoverText") && m.desc.equals(OLD_TIP)
                        && api.link(m.owner,m.name,OLD_TIP)==null && api.link(m.owner,m.name,NEW_TIP)!=null)
                    convertTipCall(body,m);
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
                        && api.inherits(m.owner,BEHAVIOR) && api.link(m.owner,m.name,m.desc)==null) {
                    var parent=api.link(m.owner,"useItemOn",NEW_USE);
                    // 仅当父类最终落到原版空交互时，才恢复旧版 PASS。保留其他父类自己的点击逻辑。
                    if (parent!=null && parent.owner().equals(BEHAVIOR))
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
                if (m.name.equals("renderBackground") && m.desc.equals("(L" + MC + "client/gui/GuiGraphics;)V")
                        && api.inherits(m.owner,SCREEN) && api.link(m.owner,m.name,m.desc) == null) {
                    boolean delegated = false;
                    if (body.name.equals("render") && body.desc.equals("(L" + MC + "client/gui/GuiGraphics;IIF)V")) {
                        for (var next=m.getNext();next!=null;next=next.getNext()) {
                            if (next instanceof JumpInsnNode || next.getOpcode()==RETURN) break;
                            if (next instanceof MethodInsnNode call && call.getOpcode()==INVOKESPECIAL && call.name.equals("render")
                                    && call.desc.equals(body.desc) && api.inherits(call.owner,SCREEN)) { delegated=true; break; }
                        }
                    }
                    // 原版父类现在会自己绘制背景，只有同一分支确实调用该入口时才合并重复绘制。
                    if (delegated) { list.set(m,new InsnNode(POP2)); continue; }
                    if (body.name.equals("render") && body.desc.equals("(L" + MC + "client/gui/GuiGraphics;IIF)V")) {
                        list.insertBefore(m,new VarInsnNode(ILOAD,2));
                        list.insertBefore(m,new VarInsnNode(ILOAD,3));
                        list.insertBefore(m,new VarInsnNode(FLOAD,4));
                        m.desc=body.desc;
                    } else if (m.getOpcode()!=INVOKESPECIAL) helper(m,"ui/Widgets",SCREEN);
                }
                if ((m.name.equals("addPieces") || m.name.equals("<init>"))
                        && m.owner.startsWith(MC + "world/level/levelgen/structure/") && api.link(m.owner,m.name,m.desc) == null) {
                    String base = MC + "world/level/levelgen/structure/";
                    String liquid = "L" + base + "templatesystem/LiquidSettings;";
                    String pad = "L" + base + "pools/DimensionPadding;";
                    String lookup = base + "pools/alias/PoolAliasLookup";
                    boolean pools = m.owner.equals(base + "pools/JigsawPlacement") && m.name.equals("addPieces");
                    boolean piece = m.owner.equals(base + "PoolElementStructurePiece") && m.name.equals("<init>");
                    String desc = m.desc.replace(")",(pools ? "L" + lookup + ";" + pad : "") + liquid + ")");
                    if ((pools || piece) && api.link(m.owner,m.name,desc) != null) {
                        if (pools) {
                            list.insertBefore(m,new FieldInsnNode(GETSTATIC,lookup,"EMPTY","L" + lookup + ";"));
                            list.insertBefore(m,new FieldInsnNode(GETSTATIC,base + "structures/JigsawStructure","DEFAULT_DIMENSION_PADDING",pad));
                        }
                        list.insertBefore(m,new FieldInsnNode(GETSTATIC,base + "structures/JigsawStructure","DEFAULT_LIQUID_SETTINGS",liquid));
                        m.desc = desc;
                    }
                }
                render.patch(body,m);
                method(m);
                if (!lookups.patch(body,m)) values.adjust(body,m);
            } else if (node instanceof TypeInsnNode type && type.getOpcode() == NEW && (type.desc.equals(ID) || type.desc.equals(MODIFIER) || type.desc.equals(DIMENSIONS))) {
                removeAllocation(list,type,errors);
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
        if (old.signature != null && api.inherits(event, LIB + "cap/IGenericEvent")) {
            genericFilter(type,old,methods,event);
            return;
        }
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
    private void genericFilter(ClassNode type, MethodNode old, Collection<MethodNode> methods, String event) {
        int start = old.signature.indexOf("L" + event + "<L");
        if (start < 0) return;
        start += event.length() + 3;
        int stop = old.signature.indexOf(';',start);
        int nested = old.signature.indexOf('<',start);
        if (nested > 0 && nested < stop) stop = nested;
        if (stop <= start) return;
        var sub = old.visibleAnnotations.stream().filter(a -> a.desc.equals("L" + SUBSCRIBE + ";")).findFirst().orElse(null);
        if (sub == null) return;
        old.visibleAnnotations.remove(sub);
        var parameter = Type.getObjectType(old.signature.substring(start,stop));
        boolean stat = (old.access & ACC_STATIC) != 0;
        var wrapped = new MethodNode(ACC_PUBLIC | (old.access & ACC_STATIC), "legacybridge$generic$" + old.name,
                old.desc,null,null);
        wrapped.visibleAnnotations = new ArrayList<>(List.of(sub));
        var code = wrapped.instructions;
        code.add(new VarInsnNode(ALOAD,stat ? 0 : 1));
        code.add(new MethodInsnNode(INVOKEINTERFACE,LIB + "cap/IGenericEvent","getGenericType","()Ljava/lang/reflect/Type;",true));
        code.add(new LdcInsnNode(parameter));
        var exit = new LabelNode();
        code.add(new JumpInsnNode(IF_ACMPNE,exit));
        if (!stat) code.add(new VarInsnNode(ALOAD,0));
        code.add(new VarInsnNode(ALOAD,stat ? 0 : 1));
        code.add(new MethodInsnNode(stat ? INVOKESTATIC : INVOKEVIRTUAL,type.name,old.name,old.desc,false));
        code.add(exit);
        Object[] locals = stat ? new Object[]{event} : new Object[]{type.name,event};
        code.add(new FrameNode(F_NEW,locals.length,locals,0,null));
        code.add(new InsnNode(RETURN));
        methods.add(wrapped);
    }
    boolean forward(ClassNode type, MethodNode old, Collection<MethodNode> methods) {
        if ((old.access & (ACC_PRIVATE | ACC_STATIC)) != 0) return false;
        if (render.forward(type,old,methods) || lookups.forward(type,old,methods)) return true;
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
        if (old.name.equals("renderBackground") && old.desc.equals("(L" + MC + "client/gui/GuiGraphics;)V") && api.inherits(type.name,SCREEN)) {
            var bridge = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE,old.name,"(L" + MC + "client/gui/GuiGraphics;IIF)V",null,null);
            bridge.instructions.add(new VarInsnNode(ALOAD,0));
            bridge.instructions.add(new VarInsnNode(ALOAD,1));
            bridge.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,type.name,old.name,old.desc,false));
            bridge.instructions.add(new InsnNode(RETURN));
            methods.add(bridge);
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
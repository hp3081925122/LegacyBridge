package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.commons.Remapper;

import static com.hp.legacybridge.boot.Api.*;

/** 路径映射与成员编号分开。具体栈形状在调用点检查。 */
final class Names extends Remapper {
    static final String REG = MC + "core/Registry";
    static final String KEY = MC + "resources/ResourceKey";
    static final String ID = MC + "resources/ResourceLocation";
    static final String BUILTIN = MC + "core/registries/BuiltInRegistries";
    static final String KEYS = MC + "core/registries/Registries";
    static final String DH = NF + "registries/DeferredHolder";
    static final String DR = NF + "registries/DeferredRegister";
    static final String OLD_REG = FG + "registries/ForgeRegistries";
    static final String OLD_OBJ = FG + "registries/RegistryObject";
    static final String OLD_TICK = FG + "event/TickEvent";
    static final String TICK = NF + "event/tick/";
    static final String RENDER = NF + "client/event/RenderFrameEvent";
    static final String CLIENT = NF + "client/event/ClientTickEvent";
    static final String EVENT_SUB = NEO + "fml/common/EventBusSubscriber";
    static final String ATTR = MC + "world/entity/ai/attributes/";
    static final String MODIFIER = ATTR + "AttributeModifier";
    static final String OPERATION = MODIFIER + "$Operation";
    static final String STACK = MC + "world/item/ItemStack";
    static final String ITEM = MC + "world/item/Item";
    static final String BLOCK = MC + "world/level/block/Block";
    static final String STATE = MC + "world/level/block/state/BlockState";
    static final String BEHAVIOR = MC + "world/level/block/state/BlockBehaviour";
    static final String LEVEL = MC + "world/level/Level";
    static final String PLAYER = MC + "world/entity/player/Player";
    static final String ENTITY = MC + "world/entity/Entity";
    static final String TAG = MC + "nbt/CompoundTag";
    static final String HOLDER = MC + "core/Holder";
    static final String MOD_CONTEXT = NEO + "fml/ModLoadingContext";
    static final String BUS = NEO + "bus/api/IEventBus";
    static final String EVENT = NEO + "bus/api/Event";
    static final String SUBSCRIBE = NEO + "bus/api/SubscribeEvent";
    private static final Map<String,String> EXACT = Map.ofEntries(
        Map.entry(FG + "fml/common/Mod$EventBusSubscriber", EVENT_SUB),
        Map.entry(FG + "fml/common/Mod$EventBusSubscriber$Bus", EVENT_SUB + "$Bus"),
        Map.entry(FG + "fml/javafmlmod/FMLJavaModLoadingContext", LIB + "Loading"),
        Map.entry(FG + "fml/DistExecutor", LIB + "Side"),
        Map.entry(FG + "fml/IExtensionPoint$DisplayTest", LIB + "DisplayTest"),
        Map.entry(FG + "client/ConfigScreenHandler$ConfigScreenFactory", LIB + "ui/ConfigFactory"),
        Map.entry(FG + "common/MinecraftForge", NF + "common/NeoForge"),
        Map.entry(FG + "common/ForgeMod", NF + "common/NeoForgeMod"),
        Map.entry(FG + "common/ForgeConfigSpec", NF + "common/ModConfigSpec"),
        Map.entry(FG + "common/ForgeSpawnEggItem", NF + "common/DeferredSpawnEggItem"),
        Map.entry(FG + "common/ForgeTier", NF + "common/SimpleTier"),
        Map.entry(FG + "common/ToolAction", NF + "common/ItemAbility"),
        Map.entry(FG + "common/ToolActions", NF + "common/ItemAbilities"),
        Map.entry(FG + "registries/IForgeRegistry", REG),
        Map.entry(OLD_REG, BUILTIN),
        Map.entry(OLD_REG + "$Keys", KEYS),
        Map.entry(OLD_OBJ, DH),
        Map.entry(FG + "event/ForgeEventFactory", NF + "event/EventHooks"),
        Map.entry(FG + "event/entity/SpawnPlacementRegisterEvent", NF + "event/entity/RegisterSpawnPlacementsEvent"),
        Map.entry(FG + "network/PacketDistributor", LIB + "net/Targets"),
        Map.entry(FG + "network/NetworkRegistry", LIB + "net/Channels"),
        Map.entry(FG + "network/NetworkHooks", LIB + "net/Buffers"),
        Map.entry(MC + "network/FriendlyByteBuf$Reader", LIB + "net/Buffers$Reader"),
        Map.entry(MC + "network/FriendlyByteBuf$Writer", LIB + "net/Buffers$Writer"),
        Map.entry(FG + "network/ServerStatusPing$ChannelData", LIB + "net/Channels$ChannelData"),
        Map.entry(FG + "network/NetworkDirection", LIB + "net/Direction"),
        Map.entry(FG + "network/NetworkEvent", LIB + "net/LegacyEvent"),
        Map.entry(FG + "network/simple/SimpleChannel", LIB + "net/Channel"),
        Map.entry(FG + "network/simple/IndexedMessageCodec", LIB + "net/Indexed"),
        Map.entry(FG + "common/ForgeHooks", NF + "common/CommonHooks"),
        Map.entry(FG + "client/ForgeHooksClient", NF + "client/ClientHooks"),
        Map.entry(FG + "client/ForgeRenderTypes", NF + "client/NeoForgeRenderTypes"),
        Map.entry(FG + "client/event/RenderGuiOverlayEvent", NF + "client/event/RenderGuiLayerEvent"),
        Map.entry(FG + "client/gui/overlay/VanillaGuiOverlay", NF + "client/gui/VanillaGuiLayers"),
        Map.entry(FG + "eventbus/api/Cancelable", NEO + "bus/api/ICancellableEvent"),
        Map.entry(FG + "eventbus/api/Event$Result", NF + "common/util/TriState"),
        Map.entry(OLD_TICK + "$Phase", LIB + "Ticks$Phase"),
        Map.entry(OLD_TICK + "$Type", LIB + "Ticks$Kind"),
        Map.entry(OLD_TICK + "$ServerTickEvent", TICK + "ServerTickEvent"),
        Map.entry(OLD_TICK + "$PlayerTickEvent", TICK + "PlayerTickEvent"),
        Map.entry(OLD_TICK + "$LevelTickEvent", TICK + "LevelTickEvent"),
        Map.entry(OLD_TICK + "$ClientTickEvent", CLIENT),
        Map.entry(OLD_TICK + "$RenderTickEvent", RENDER)
    );
    final Set<String> features = new TreeSet<>();
    private final Api api;
    Names(Api api) { this.api = api; }

    @Override public String map(String name) {
        String exact = EXACT.get(name);
        if (exact != null) return exact;
        if (!name.startsWith(FG)) return name;
        int split = name.lastIndexOf('$');
        if (split > 0) {
            String enclosing = map(name.substring(0, split));
            return enclosing + name.substring(split);
        }
        String tail = name.substring(FG.length());
        if (tail.startsWith("eventbus/")) return NEO + "bus/" + tail.substring(9);
        if (tail.startsWith("api/distmarker/") || tail.startsWith("fml/") || tail.startsWith("accesstransformer/")) return NEO + tail;
        if (tail.startsWith("forgespi/")) return NEO + "neo" + tail;
        String mapped = NF + tail;
        if (api.type(mapped) == null) {
            int at = mapped.lastIndexOf("/IForge");
            if (at != -1) {
                String extension = mapped.substring(0, at) + "/I" + mapped.substring(at + 7) + "Extension";
                if (api.type(extension) != null) return extension;
            }
        }
        return mapped;
    }
    @Override public String mapMethodName(String owner, String name, String descriptor) {
        if (name.startsWith("m_") || name.startsWith("f_")) name = api.rename(name);
        if (owner.equals(MC + "world/food/FoodProperties$Builder")) return switch (name) {
            case "saturationMod" -> "saturationModifier";
            case "alwaysEat" -> "alwaysEdible";
            default -> name;
        };
        if (owner.startsWith(FG + "client/event/ScreenEvent$MouseScrolled") && name.equals("getScrollDelta")) return "getScrollDeltaY";
        if (owner.equals(OLD_OBJ) && name.equals("isPresent")) return "isBound";
        if (owner.equals(FG + "registries/IForgeRegistry")) return switch (name) {
            case "getRegistryKey" -> "key";
            case "getValue" -> "get";
            case "getKeys" -> "keySet";
            case "getEntries" -> "entrySet";
            case "getCodec" -> "byNameCodec";
            default -> name;
        };
        if (owner.startsWith(OLD_TICK + "$") && name.equals("haveTime")) return "hasTime";
        return name;
    }
    @Override public String mapFieldName(String owner, String name, String descriptor) {
        if (name.startsWith("f_")) name = api.rename(name);
        if (owner.equals(OPERATION)) return switch (name) {
            case "ADDITION" -> "ADD_VALUE";
            case "MULTIPLY_BASE" -> "ADD_MULTIPLIED_BASE";
            case "MULTIPLY_TOTAL" -> "ADD_MULTIPLIED_TOTAL";
            default -> name;
        };
        if (name.equals("GRASS") && (owner.equals(MC + "world/level/block/Blocks") || owner.equals(MC + "world/item/Items"))) return "SHORT_GRASS";
        if (owner.equals(FG + "fml/common/Mod$EventBusSubscriber$Bus") && name.equals("FORGE")) return "GAME";
        if (owner.equals(FG + "eventbus/api/Event$Result")) return switch (name) {
            case "ALLOW" -> "TRUE";
            case "DENY" -> "FALSE";
            default -> name;
        };
        return name;
    }
    @Override public String mapInvokeDynamicMethodName(String name, String desc) { return api.rename(name); }
    static String registryName(String id, boolean keys) {
        return switch (id) {
            case "POI_TYPES" -> "POINT_OF_INTEREST_TYPE";
            case "ACTIVITIES" -> "ACTIVITY";
            case "WORLD_CARVERS" -> "CARVER";
            case "MENU_TYPES" -> "MENU";
            case "BLOCK_STATE_PROVIDER_TYPES" -> keys ? "BLOCK_STATE_PROVIDER_TYPE" : "BLOCKSTATE_PROVIDER_TYPE";
            case "DISPLAY_CONTEXTS" -> "ITEM_DISPLAY_CONTEXT";
            case "CHUNK_STATUS" -> id;
            default -> id.endsWith("S") ? id.substring(0, id.length() - 1) : id;
        };
    }
}

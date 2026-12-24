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
    static final String ENCH = MC + "world/item/enchantment/Enchantment";
    static final String MAGIC = LIB + "EnchantmentRef";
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
        Map.entry(FG + "event/entity/living/LivingEvent$LivingTickEvent", LIB + "event/Combat$Tick"),
        Map.entry(FG + "event/entity/living/LivingAttackEvent", LIB + "event/Combat$Attack"),
        Map.entry(FG + "event/entity/living/LivingHurtEvent", LIB + "event/Combat$Hurt"),
        Map.entry(FG + "event/entity/living/LivingDamageEvent", LIB + "event/Combat$Damage"),
        Map.entry(FG + "common/util/Lazy", LIB + "LegacyLazy"),
        Map.entry("com/mojang/blaze3d/audio/OggAudioStream", MC + "client/sounds/JOrbisAudioStream"),
        Map.entry(MC + "world/level/chunk/ChunkStatus", MC + "world/level/chunk/status/ChunkStatus"),
        Map.entry(MC + "network/chat/contents/LiteralContents", MC + "network/chat/contents/PlainTextContents$LiteralContents"),
        Map.entry(MC + "client/gui/components/toasts/SystemToast$SystemToastIds",MC + "client/gui/components/toasts/SystemToast$SystemToastId"),
        Map.entry(FG + "items/wrapper/EmptyHandler", NF + "items/wrapper/EmptyItemHandler"),
        Map.entry(FG + "common/util/LazyOptional", LIB + "cap/LazyOptional"),
        Map.entry(FG + "common/util/NonNullConsumer", LIB + "cap/NonNullConsumer"),
        Map.entry(FG + "common/util/NonNullFunction", LIB + "cap/NonNullFunction"),
        Map.entry(FG + "common/util/NonNullPredicate", LIB + "cap/NonNullPredicate"),
        Map.entry(FG + "common/util/NonNullSupplier", LIB + "cap/NonNullSupplier"),
        Map.entry(FG + "common/capabilities/Capability", LIB + "cap/Capability"),
        Map.entry(FG + "common/capabilities/CapabilityToken", LIB + "cap/CapabilityToken"),
        Map.entry(FG + "common/capabilities/CapabilityManager", LIB + "cap/CapabilityManager"),
        Map.entry(FG + "common/capabilities/ForgeCapabilities", LIB + "cap/ForgeCapabilities"),
        Map.entry(FG + "common/capabilities/ICapabilityProvider", LIB + "cap/ICapabilityProvider"),
        Map.entry(FG + "common/capabilities/ICapabilityProviderImpl", LIB + "cap/ICapabilityProviderImpl"),
        Map.entry(FG + "common/capabilities/CapabilityDispatcher", LIB + "cap/CapabilityDispatcher"),
        Map.entry(FG + "common/capabilities/ICapabilitySerializable", LIB + "cap/ICapabilitySerializable"),
        Map.entry(FG + "common/capabilities/AutoRegisterCapability", LIB + "cap/AutoRegisterCapability"),
        Map.entry(FG + "common/capabilities/CapabilityProvider", LIB + "cap/CapabilityProvider"),
        Map.entry(FG + "eventbus/api/GenericEvent", LIB + "cap/GenericEvent"),
        Map.entry(FG + "eventbus/api/IGenericEvent", LIB + "cap/IGenericEvent"),
        Map.entry(FG + "event/AttachCapabilitiesEvent", LIB + "cap/AttachCapabilitiesEvent"),
        Map.entry(FG + "common/capabilities/RegisterCapabilitiesEvent", NF + "capabilities/RegisterCapabilitiesEvent"),
        Map.entry(RenderCalls.V + "BufferBuilder", RenderCalls.BUFFER),
        Map.entry(RenderCalls.V + "BufferBuilder$RenderedBuffer", RenderCalls.BUFFER + "$RenderedBuffer"),
        Map.entry(RenderCalls.V + "BufferBuilder$DrawState", RenderCalls.V + "MeshData$DrawState"),
        Map.entry(RenderCalls.V + "DefaultedVertexConsumer", LIB + "ui/LegacyDefaultColor"),
        Map.entry(FG + "event/entity/living/MobSpawnEvent$FinalizeSpawn", NF + "event/entity/living/FinalizeSpawnEvent"),
        Map.entry(ENCH, MAGIC),
        Map.entry(ENCH + "$Rarity", MAGIC + "$Rarity"),
        Map.entry(FG + "fml/DistExecutor", LIB + "Side"),
        Map.entry(FG + "fml/IExtensionPoint$DisplayTest", LIB + "DisplayTest"),
        Map.entry(FG + "client/ConfigScreenHandler$ConfigScreenFactory", LIB + "ui/ConfigFactory"),
        Map.entry(FG + "common/MinecraftForge", NF + "common/NeoForge"),
        Map.entry(FG + "common/ForgeMod", NF + "common/NeoForgeMod"),
        Map.entry(FG + "common/ForgeConfigSpec", NF + "common/ModConfigSpec"),
        Map.entry(FG + "common/ForgeSpawnEggItem", NF + "common/DeferredSpawnEggItem"),
        Map.entry(RecipeCalls.P + "SimpleCraftingRecipeSerializer$Factory",RecipeCalls.TARGET+"$Factory"),
        Map.entry("com/mojang/serialization/DataResult$PartialResult","com/mojang/serialization/DataResult$Error"),
        Map.entry(MC+"world/item/alchemy/PotionUtils",EffectCalls.TARGET),
        Map.entry(MC + "world/item/BowlFoodItem",LIB + "LegacyContent$Bowl"),
        Map.entry(FG + "common/util/ForgeSoundType", NF + "common/util/DeferredSoundType"),
        Map.entry(FG + "common/ForgeTier",EquipmentCalls.TIERS + "$Custom"),
        Map.entry(FG + "common/TierSortingRegistry",EquipmentCalls.TIERS),
        Map.entry(MC + "world/item/ArmorMaterial",EquipmentCalls.ARMOR + "$Material"),
        Map.entry(MC + "world/item/ArmorMaterials",EquipmentCalls.ARMOR + "$Builtin"),
        Map.entry(FG + "common/ToolAction", NF + "common/ItemAbility"),
        Map.entry(FG + "common/ToolActions", NF + "common/ItemAbilities"),
        Map.entry(LootCalls.LOOT + "LootDataManager",LootCalls.TABLES + "$Data"),
            Map.entry(LootCalls.LOOT + "LootDataResolver",LootCalls.TABLES + "$Resolver"),
            Map.entry(LootCalls.LOOT + "LootDataId",LootCalls.TABLES + "$Id"),
            Map.entry(LootCalls.LOOT + "LootDataType",LootCalls.TABLES + "$Type"),
            Map.entry(LootCalls.LOOT + "entries/LootTableReference",LootCalls.LOOT + "entries/NestedLootTable"),
            Map.entry(FG + "event/entity/living/LootingLevelEvent", LootCalls.AMOUNT + "$LevelEvent"),
            Map.entry(MC + "commands/CommandRuntimeException", LIB + "LegacyCommands$Failure"),
            Map.entry(MC + "advancements/Advancement", MC + "advancements/AdvancementHolder"),
            Map.entry(MC + "advancements/AdvancementList", MC + "advancements/AdvancementTree"),
            Map.entry(MC + "advancements/FrameType", MC + "advancements/AdvancementType"),
            Map.entry(MC + "client/gui/screens/GenericDirtMessageScreen", MC + "client/gui/screens/GenericMessageScreen"),
            Map.entry(MC + "client/gui/screens/PopupScreen", MC + "client/gui/components/PopupScreen"),
            Map.entry(MC + "client/gui/screens/SymlinkWarningScreen", MC + "client/gui/screens/NoticeWithLinkScreen"),
            Map.entry(MC + "client/gui/screens/SimpleOptionsSubScreen", LIB + "ui/LegacySimpleOptions"),
            Map.entry(MC + "advancements/critereon/SimpleCriterionTrigger", LIB + "LegacyCriteria$Trigger"),
            Map.entry(MC + "advancements/critereon/AbstractCriterionTriggerInstance", LIB + "LegacyCriteria$Instance"),
            Map.entry(MC + "advancements/critereon/DeserializationContext", LIB + "LegacyCriteria$ReadContext"),
            Map.entry(MC + "advancements/critereon/SerializationContext", LIB + "LegacyCriteria$WriteContext"),
            Map.entry(FG + "registries/IForgeRegistry", REG),
            Map.entry(FG + "registries/tags/ITagManager", LIB + "LegacyTags$Manager"),
            Map.entry(FG + "registries/tags/ITag", LIB + "LegacyTags$Tag"),
            Map.entry(FG + "registries/tags/IReverseTag", LIB + "LegacyTags$Reverse"),
        Map.entry(OLD_REG, BUILTIN),
        Map.entry(OLD_REG + "$Keys", KEYS),
        Map.entry(OLD_OBJ, DH),
        Map.entry(FG + "event/ForgeEventFactory", NF + "event/EventHooks"),
        Map.entry(FG + "network/PlayMessages$SpawnEntity", LIB + "entity/SpawnFactories$Message"),
            Map.entry(FG + "entity/IEntityAdditionalSpawnData", EntityCalls.STATE + "$Additional"),
        Map.entry(MC + "world/entity/MobType", EntityCalls.KINDS),
        Map.entry(MC + "world/entity/SpawnPlacements$Type", EntityCalls.PLACEMENT),
        Map.entry(FG + "event/entity/SpawnPlacementRegisterEvent", NF + "event/entity/RegisterSpawnPlacementsEvent"),
        Map.entry(FG + "network/PacketDistributor", LIB + "net/Targets"),
        Map.entry(FG + "network/NetworkRegistry", LIB + "net/Channels"),
        Map.entry(FG + "network/IContainerFactory", LIB + "net/Buffers$Factory"),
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
        Map.entry(FG + "client/event/RegisterGuiOverlaysEvent", NF + "client/event/RegisterGuiLayersEvent"),
        Map.entry(FG + "client/gui/overlay/ForgeGui", MC + "client/gui/Gui"),
        Map.entry(FG + "client/gui/overlay/VanillaGuiOverlay", LIB + "ui/Layers$Vanilla"),
        Map.entry(FG + "client/gui/overlay/NamedGuiOverlay", LIB + "ui/Layers$Named"),
        Map.entry(FG + "client/gui/overlay/GuiOverlayManager", LIB + "ui/Layers"),
        Map.entry(FG + "client/gui/overlay/IGuiOverlay", LIB + "ui/Layers$Overlay"),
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
        if (name.equals(FG+"network/PlayMessages$SpawnEntity")) features.add("CustomSpawn");
        if (name.equals(MC+"server/PlayerAdvancements")) features.add("Progress");
        if (name.equals(MC+"commands/Commands")) features.add("Commands");
        if (name.equals(RecipeCalls.R) || name.equals(RecipeCalls.MANAGER) || name.startsWith(RecipeCalls.P+"SimpleCraftingRecipeSerializer")) features.add("Recipes");
        if (name.startsWith(WidgetCalls.SCREEN_DIR)) {
            var relative=name.substring(WidgetCalls.SCREEN_DIR.length());
            String moved=WidgetCalls.SCREEN_DIR+"options/"+relative;
            if (api.type(name)==null && api.type(moved)!=null) return moved;
        }
        if (name.equals(WidgetCalls.UI+"EditBox")) features.add("EditClock");
        if (name.startsWith(WidgetCalls.UI) && (name.endsWith("SelectionList") || name.endsWith("OptionsList"))) features.add("Lists");
        if (name.equals(MC+"world/entity/AreaEffectCloud")) features.add("Cloud");
        if (name.equals(MC+"world/level/block/StairBlock")) features.add("Stairs");
        if (name.equals(MC+"world/item/trading/MerchantOffer")) features.add("Offers");
        String exact = EXACT.get(name);
        if (exact != null) {
            if (exact.equals(LootCalls.AMOUNT + "$LevelEvent")) features.add("Looting");
            if (exact.equals(EquipmentCalls.TIERS)) features.add("TierOrder");
            if (exact.equals(LIB + "LegacyTags$Manager")) features.add("LegacyTags");
            if (name.startsWith(FG + "common/capabilities/") || exact.equals(LIB + "cap/AttachCapabilitiesEvent")) features.add("Caps");
            if (exact.equals(LIB + "cap/AttachCapabilitiesEvent")) features.add("CapsAttach");
            if (name.startsWith(FG + "client/gui/overlay/") || name.equals(FG + "client/event/RenderGuiOverlayEvent")) features.add("Layers");
            if (exact.startsWith(LIB + "event/Combat$")) features.add(exact.substring(exact.lastIndexOf('$')+1));
            return exact;
        }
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
        if (owner.equals(FG + "fml/ModLoadingContext") && name.equals("getContainer")
                && descriptor.equals("()L" + FG + "fml/ModContainer;")) return "getActiveContainer";
        if (owner.equals(LootCalls.BUILT) && name.equals("m_78769_") && descriptor.equals(LootCalls.REGISTER)) return "register";
        if (name.equals("getLootingLevel") && owner.equals(FG+"event/entity/living/LivingDropsEvent")) features.add("Looting");
        if (owner.equals(FG+"network/NetworkHooks") && name.equals("getEntitySpawningPacket")
                || owner.equals(ENTITY+"Type$Builder") && name.equals("setCustomClientFactory")) features.add("CustomSpawn");
        if (name.equals("isDurationEffectTick") && descriptor.equals("(II)Z")) return "shouldApplyEffectTickThisTick";
        if (name.equals("setCustomName") && descriptor.equals("(L" + MC + "network/chat/Component;)V")) features.add("ContainerName");
        if (owner.equals(MC + "client/gui/screens/MenuScreens") && name.equals("register")) features.add("MenuScreens");
        if (owner.equals(MC + "world/food/FoodProperties$Builder")) return switch (name) {
            case "saturationMod" -> "saturationModifier";
            case "alwaysEat" -> "alwaysEdible";
            default -> name;
        };
        if ((owner.startsWith(FG + "client/event/ScreenEvent$MouseScrolled") || owner.equals(FG + "client/event/InputEvent$MouseScrollingEvent")) && name.equals("getScrollDelta")) return "getScrollDeltaY";
        if ((owner.equals(HOLDER) || owner.startsWith(HOLDER + "$")) && name.equals("get") && descriptor.equals("()Ljava/lang/Object;")) return "value";
        if (owner.equals(MC + "advancements/critereon/ItemPredicate") && name.equals("matches")) return "test";
        if (owner.equals(MC + "util/random/WeightedEntry$Wrapper") && name.equals("getData")) return "data";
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
        if (owner.equals(LootCalls.LOOT+"parameters/LootContextParams")) return switch(name) {
            case "KILLER_ENTITY" -> "ATTACKING_ENTITY";
            case "DIRECT_KILLER_ENTITY" -> "DIRECT_ATTACKING_ENTITY";
            default -> name;
        };
        if (owner.equals(LootCalls.LOOT+"LootContext$EntityTarget")) return switch(name) {
            case "KILLER" -> "ATTACKER";
            case "DIRECT_KILLER" -> "DIRECT_ATTACKER";
            case "KILLER_PLAYER" -> "ATTACKING_PLAYER";
            default -> name;
        };
        if (owner.equals(FG + "common/Tags$Items") || owner.equals(FG + "common/Tags$Blocks")) {
            String candidate = switch (name) {
                case "GLASS" -> "GLASS_BLOCKS";
                case "GLASS_COLORLESS" -> "GLASS_BLOCKS_COLORLESS";
                case "GLASS_TINTED" -> "GLASS_BLOCKS_TINTED";
                case "SHEARS" -> "TOOLS_SHEAR";
                case "STRING" -> "STRINGS";
                case "SLIMEBALLS" -> "SLIME_BALLS";
                case "STONE" -> "STONES";
                case "SAND" -> "SANDS";
                case "GRAVEL" -> "GRAVELS";
                case "GUNPOWDER" -> "GUNPOWDERS";
                default -> name;
            };
            if (api.link(map(owner),candidate,mapDesc(descriptor)) != null) return candidate;
        }
        if (owner.equals(MC + "world/entity/EquipmentSlot$Type") && name.equals("ARMOR")) return "HUMANOID_ARMOR";
        if (owner.equals(ENCH + "s")) return switch (name) {
            case "BLOCK_FORTUNE" -> "FORTUNE";
            case "FLAMING_ARROWS" -> "FLAME";
            case "ALL_DAMAGE_PROTECTION" -> "PROTECTION";
            case "INFINITY_ARROWS" -> "INFINITY";
            case "MOB_LOOTING" -> "LOOTING";
            case "BLOCK_EFFICIENCY" -> "EFFICIENCY";
            case "PUNCH_ARROWS" -> "PUNCH";
            case "FISHING_SPEED" -> "LURE";
            case "POWER_ARROWS" -> "POWER";
            case "FISHING_LUCK" -> "LUCK_OF_THE_SEA";
            case "FALL_PROTECTION" -> "FEATHER_FALLING";
            default -> name;
        };
        if (owner.equals(OPERATION)) return switch (name) {
            case "ADDITION" -> "ADD_VALUE";
            case "MULTIPLY_BASE" -> "ADD_MULTIPLIED_BASE";
            case "MULTIPLY_TOTAL" -> "ADD_MULTIPLIED_TOTAL";
            default -> name;
        };
        if (owner.equals(ITEM + "s") && name.equals("SCUTE")) return "TURTLE_SCUTE";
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

package com.hp.legacybridge.plugin;

import java.util.*;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.*;

/** 仅在发现阶段确实接纳了相关旧包时加载对应的运行时钩子。 */
public final class BridgePlugin implements IMixinConfigPlugin {
    private static final String KEY = "legacybridge.internal.hooks";
    private Set<String> active = Set.of();
    @Override public void onLoad(String pkg) {
        active = new HashSet<>(Arrays.asList(System.getProperty(KEY,"").split(",")));
    }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        return switch (mixin.substring(mixin.lastIndexOf('.') + 1)) {
            case "CapabilityContainerMixin","CapabilityHostMixin","CapabilityBlockMixin","CapabilityEntityMixin",
                 "CapabilityStackMixin","CapabilityItemMixin" -> active.contains("Caps");
            case "CapabilityAttachMixin" -> active.contains("CapsAttach");
            case "NameContainerMixin" -> active.contains("ContainerName");
            case "SpawnBuilderMixin","ClientSpawnMixin" -> active.contains("CustomSpawn");
            case "LootingMixin" -> active.contains("Looting");
            case "AdvancementAccessMixin" -> active.contains("Progress");
            case "CommandAccessMixin" -> active.contains("Commands");
            case "PlacementAccessMixin" -> active.contains("Placement");
            case "FactoryAccessMixin" -> active.contains("EntityKinds");
            case "EntityTagsMixin" -> active.contains("EntityKinds") || active.contains("TierOrder") || active.contains("LegacyTags");
            case "CraftingGridMixin","RecipeContextMixin","RecipeHolderMixin" -> active.contains("Recipes");
            case "CloudAccessMixin" -> active.contains("Cloud");
            case "EffectAccessMixin" -> !System.getProperty("legacybridge.internal.mods","").isBlank();
            case "StairAccessMixin" -> active.contains("Stairs");
            case "OfferAccessMixin" -> active.contains("Offers");
            case "TierDurabilityMixin" -> active.contains("ToolDurability");
            case "EditClockMixin" -> active.contains("EditClock");
            case "ListControlMixin" -> active.contains("Lists");
            case "MenuAccessMixin" -> active.contains("MenuScreens");
            case "GuiLayersMixin" -> active.contains("Layers");
            case "LivingTickMixin" -> active.contains("Tick");
            case "AttackMixin", "PlayerAttackMixin" -> active.contains("Attack");
            case "DamageAccessMixin" -> active.contains("Hurt") || active.contains("Damage");
            case "BeforeArmorMixin" -> active.contains("Hurt");
            case "AfterAbsorptionMixin" -> active.contains("Damage");
            default -> false;
        };
    }
    @Override public String getRefMapperConfig() { return null; }
    @Override public List<String> getMixins() { return null; }
    @Override public void acceptTargets(Set<String> own, Set<String> others) {}
    @Override public void preApply(String target, ClassNode original, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode patched, String mixin, IMixinInfo info) {}
}
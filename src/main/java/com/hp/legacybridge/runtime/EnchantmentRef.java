package com.hp.legacybridge.runtime;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** 保持静态常量的对象身份，只在有世界上下文时解析数据包中的实际附魔。 */
public final class EnchantmentRef {
    private static final Map<ResourceKey<Enchantment>, EnchantmentRef> REFERENCES = new ConcurrentHashMap<>();
    final ResourceKey<Enchantment> key;
    private EnchantmentRef(ResourceKey<Enchantment> key) { this.key = key; }
    public static EnchantmentRef of(ResourceKey<Enchantment> key) { return REFERENCES.computeIfAbsent(key,EnchantmentRef::new); }
    public static EnchantmentRef of(Holder<?> value) {
        if (value == null) return null;
        var id = value.unwrapKey().orElseThrow().location();
        return of(ResourceKey.create(Registries.ENCHANTMENT,id));
    }
    public static HolderLookup.RegistryLookup<Enchantment> registry() { return RegistryViews.lookup(Lookups.provider(),Registries.ENCHANTMENT); }
    public Holder<Enchantment> holder() { return registry().getOrThrow(key); }
    private Enchantment resolve() { return holder().value(); }
    public int getMinLevel() { return resolve().getMinLevel(); }
    public int getMaxLevel() { return resolve().getMaxLevel(); }
    public int getMinCost(int level) { return resolve().getMinCost(level); }
    public int getMaxCost(int level) { return resolve().getMaxCost(level); }
    public Map<EquipmentSlot,ItemStack> getSlotItems(LivingEntity entity) { return resolve().getSlotItems(entity); }
    public boolean isCompatibleWith(EnchantmentRef other) { return Enchantment.areCompatible(holder(),other.holder()); }
    public boolean canEnchant(ItemStack stack) { return resolve().canEnchant(stack); }
    public boolean canApplyAtEnchantingTable(ItemStack stack) { return resolve().isPrimaryItem(stack); }
    public String getDescriptionId() { return key.location().toLanguageKey("enchantment"); }
    public Component getFullname(int level) { return Enchantment.getFullname(holder(),level); }
    public boolean isCurse() { return holder().is(EnchantmentTags.CURSE); }
    public boolean isTreasureOnly() { return holder().is(EnchantmentTags.TREASURE); }
    public boolean isTradeable() { return holder().is(EnchantmentTags.TRADEABLE); }
    public boolean isDiscoverable() { return holder().is(EnchantmentTags.ON_RANDOM_LOOT) || holder().is(EnchantmentTags.IN_ENCHANTING_TABLE); }
    public Rarity getRarity() {
        int weight = resolve().getWeight();
        return weight >= 10 ? Rarity.COMMON : weight >= 5 ? Rarity.UNCOMMON : weight >= 2 ? Rarity.RARE : Rarity.VERY_RARE;
    }
    public enum Rarity {
        COMMON(10),UNCOMMON(5),RARE(2),VERY_RARE(1);
        private final int weight;
        Rarity(int weight) { this.weight = weight; }
        public int getWeight() { return weight; }
    }
    @Override public String toString() { return key.location().toString(); }
}
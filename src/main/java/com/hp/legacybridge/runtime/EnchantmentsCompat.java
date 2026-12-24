package com.hp.legacybridge.runtime;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.*;
import net.minecraft.resources.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.*;

public final class EnchantmentsCompat {
    private EnchantmentsCompat() {}
    public static float getDamageBonus(ItemStack stack,com.hp.legacybridge.runtime.entity.LegacyKinds kind) {
        int sharpness = level(Enchantments.SHARPNESS,stack);
        float bonus = sharpness > 0 ? 1 + (sharpness-1)*0.5F : 0;
        if (kind == com.hp.legacybridge.runtime.entity.LegacyKinds.UNDEAD) bonus += 2.5F*level(Enchantments.SMITE,stack);
        if (kind == com.hp.legacybridge.runtime.entity.LegacyKinds.ARTHROPOD) bonus += 2.5F*level(Enchantments.BANE_OF_ARTHROPODS,stack);
        if (kind == com.hp.legacybridge.runtime.entity.LegacyKinds.WATER) bonus += 2.5F*level(Enchantments.IMPALING,stack);
        return bonus;
    }
    public static Holder<Enchantment> wrap(EnchantmentRef ref) { return ref == null ? null : ref.holder(); }
    public static int getItemEnchantmentLevel(EnchantmentRef enchantment, ItemStack stack) { return stack.getEnchantmentLevel(enchantment.holder()); }
    public static int getTagEnchantmentLevel(EnchantmentRef enchantment, ItemStack stack) {
        return EnchantmentHelper.getTagEnchantmentLevel(enchantment.holder(),stack);
    }
    public static int getEnchantmentLevel(EnchantmentRef enchantment, LivingEntity holder) {
        return EnchantmentHelper.getEnchantmentLevel(enchantment.holder(),holder);
    }
    public static CompoundTag storeEnchantment(ResourceLocation id, int level) {
        var tag = new CompoundTag();
        tag.putString("id",String.valueOf(id));
        setEnchantmentLevel(tag,level);
        return tag;
    }
    public static void setEnchantmentLevel(CompoundTag tag, int level) { tag.putShort("lvl",(short)level); }
    public static int getEnchantmentLevel(CompoundTag tag) { return Math.clamp(tag.getInt("lvl"),0,255); }
    public static ResourceLocation getEnchantmentId(CompoundTag tag) { return ResourceLocation.tryParse(tag.getString("id")); }
    public static ResourceLocation getEnchantmentId(EnchantmentRef enchantment) { return enchantment == null ? null : enchantment.key.location(); }
    private static ListTag list(ItemStack stack,String name) {
        var root = Stacks.getTag(stack);
        return root == null ? new ListTag() : root.getList(name,Tag.TAG_COMPOUND);
    }
    public static ListTag getEnchantmentTags(ItemStack stack) { return list(stack,"Enchantments"); }
    public static ListTag bookEnchantments(ItemStack stack) { return list(stack,"StoredEnchantments"); }
    public static ListTag serialize(ItemEnchantments values) {
        var list = new ListTag();
        for (var entry : values.entrySet()) {
            entry.getKey().unwrapKey().ifPresent(key -> list.add(storeEnchantment(key.location(),entry.getIntValue())));
        }
        return list;
    }
    public static Map<EnchantmentRef,Integer> deserializeEnchantments(ListTag tag) {
        var result = new LinkedHashMap<EnchantmentRef,Integer>();
        if (tag.isEmpty()) return result;
        var registry = EnchantmentRef.registry();
        for (int i=0; i<tag.size(); i++) {
            var element = tag.getCompound(i);
            var id = getEnchantmentId(element);
            if (id == null) continue;
            var key = ResourceKey.create(Registries.ENCHANTMENT,id);
            if (registry.get(key).isPresent()) result.put(EnchantmentRef.of(key),getEnchantmentLevel(element));
        }
        return result;
    }
    public static ItemEnchantments build(Map<EnchantmentRef,Integer> map, ItemEnchantments before) {
        var next = new ItemEnchantments.Mutable(before == null ? ItemEnchantments.EMPTY : before);
        next.removeIf(entry -> true);
        map.forEach((key,level) -> { if (key != null) next.set(key.holder(),level); });
        return next.toImmutable();
    }
    public static Map<EnchantmentRef,Integer> getEnchantments(ItemStack stack) { return asMap(EnchantmentHelper.getEnchantmentsForCrafting(stack)); }
    public static Map<EnchantmentRef,Integer> getAllEnchantments(ItemStack stack) { return asMap(stack.getAllEnchantments(EnchantmentRef.registry())); }
    private static Map<EnchantmentRef,Integer> asMap(ItemEnchantments values) {
        var result = new LinkedHashMap<EnchantmentRef,Integer>();
        for (var entry : values.entrySet()) result.put(EnchantmentRef.of(entry.getKey()), entry.getIntValue());
        return result;
    }
    public static void setEnchantments(Map<EnchantmentRef,Integer> map,ItemStack stack) {
        EnchantmentHelper.setEnchantments(stack,build(map,EnchantmentHelper.getEnchantmentsForCrafting(stack)));
    }
    private static int level(ResourceKey<Enchantment> key,ItemStack stack) { return stack.getEnchantmentLevel(EnchantmentRef.of(key).holder()); }
    private static int level(ResourceKey<Enchantment> key,LivingEntity entity) { return getEnchantmentLevel(EnchantmentRef.of(key),entity); }
    public static boolean hasBindingCurse(ItemStack item) { return level(Enchantments.BINDING_CURSE,item)>0; }
    public static boolean hasVanishingCurse(ItemStack item) { return level(Enchantments.VANISHING_CURSE,item)>0; }
    public static int getFishingLuckBonus(ItemStack item) { return level(Enchantments.LUCK_OF_THE_SEA,item); }
    public static int getFishingSpeedBonus(ItemStack item) { return level(Enchantments.LURE,item); }
    public static int getLoyalty(ItemStack item) { return level(Enchantments.LOYALTY,item); }
    public static int getRiptide(ItemStack item) { return level(Enchantments.RIPTIDE,item); }
    public static int getMobLooting(LivingEntity entity) { return level(Enchantments.LOOTING,entity); }
    public static int getBlockEfficiency(LivingEntity entity) { return level(Enchantments.EFFICIENCY,entity); }
    public static int getKnockbackBonus(LivingEntity entity) { return level(Enchantments.KNOCKBACK,entity); }
    public static int getFireAspect(LivingEntity entity) { return level(Enchantments.FIRE_ASPECT,entity); }
    public static int getRespiration(LivingEntity entity) { return level(Enchantments.RESPIRATION,entity); }
    public static int getDepthStrider(LivingEntity entity) { return level(Enchantments.DEPTH_STRIDER,entity); }
}
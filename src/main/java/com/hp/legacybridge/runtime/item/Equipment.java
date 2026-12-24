package com.hp.legacybridge.runtime.item;

import com.google.common.collect.*;
import com.hp.legacybridge.runtime.References;
import java.util.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.state.BlockState;

public final class Equipment {
    private Equipment() {}
    private static final Map<Item.Properties,Integer> DURABILITY = new MapMaker().weakKeys().makeMap();
    private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.FEET,
            EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD);
    public static Item.Properties durability(Item.Properties props,int value) {
        DURABILITY.put(props,value);
        return props.durability(value);
    }
    public static Item.Properties defaultDurability(Item.Properties props,int value) {
        return DURABILITY.getOrDefault(props,0) == 0 ? durability(props,value) : props;
    }
    public static Item.Properties tierDurability(Item.Properties props,int value) {
        return DURABILITY.getOrDefault(props,0) == 0 ? props.durability(value) : props;
    }
    public interface Slots {
        Multimap<Attribute,AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot);
    }
    public interface PerStack {
        Multimap<Attribute,AttributeModifier> getAttributeModifiers(EquipmentSlot slot,ItemStack stack);
    }
    private static void append(ItemAttributeModifiers.Builder builder,EquipmentSlot slot,Multimap<Attribute,AttributeModifier> source) {
        var group = EquipmentSlotGroup.bySlot(slot);
        source.forEach((attribute,modifier) -> builder.add(References.wrap(attribute),modifier,group));
    }
    public static ItemAttributeModifiers collect(Slots item) {
        var builder = ItemAttributeModifiers.builder();
        for (var slot : SLOTS) append(builder,slot,item.getDefaultAttributeModifiers(slot));
        return builder.build();
    }
    public static ItemAttributeModifiers collect(PerStack item,ItemStack stack) {
        var builder = ItemAttributeModifiers.builder();
        for (var slot : SLOTS) append(builder,slot,item.getAttributeModifiers(slot,stack));
        return builder.build();
    }
    public static Multimap<Attribute,AttributeModifier> extract(EquipmentSlot slot,ItemAttributeModifiers values) {
        var result = ImmutableMultimap.<Attribute,AttributeModifier>builder();
        values.forEach(slot,(key,value) -> result.put(key.value(),value));
        return result.build();
    }
    private static ItemAttributeModifiers base(Item item) {
        var component = item.components().get(DataComponents.ATTRIBUTE_MODIFIERS);
        return component != null && !component.modifiers().isEmpty() ? component : item.getDefaultAttributeModifiers();
    }
    public static Multimap<Attribute,AttributeModifier> getDefaultAttributeModifiers(Item item,EquipmentSlot slot) {
        return item instanceof Slots old ? old.getDefaultAttributeModifiers(slot) : extract(slot,base(item));
    }
    public static Multimap<Attribute,AttributeModifier> getAttributeModifiers(ItemStack stack,EquipmentSlot slot) {
        return extract(slot,stack.getAttributeModifiers());
    }
    public static Multimap<Attribute,AttributeModifier> getAttributeModifiers(Item item,EquipmentSlot slot,ItemStack stack) {
        if (item instanceof PerStack old) return old.getAttributeModifiers(slot,stack);
        var component = item.components().get(DataComponents.ATTRIBUTE_MODIFIERS);
        return extract(slot,component != null && !component.modifiers().isEmpty() ? component : item.getDefaultAttributeModifiers(stack));
    }
    public static float getAttackDamage(Item item) {
        if (item instanceof LegacyTools.Tool old) return old.getAttackDamage();
        for (var entry : base(item).modifiers()) {
            if (entry.modifier().is(Item.BASE_ATTACK_DAMAGE_ID)) return (float)entry.modifier().amount();
        }
        return 0;
    }
    public static int getChargeDuration(ItemStack stack) {
        int level = stack.getEnchantmentLevel(com.hp.legacybridge.runtime.EnchantmentRef.of(
                net.minecraft.world.item.enchantment.Enchantments.QUICK_CHARGE).holder());
        return 25 - level * 5;
    }
    public static int getUseDuration(ItemStack stack) { return getUseDuration(stack.getItem(),stack); }
    public static int getUseDuration(Item item,ItemStack stack) {
        if (item instanceof Duration legacy) return legacy.getUseDuration(stack);
        return item instanceof CrossbowItem ? getChargeDuration(stack)+3 : item.getUseDuration(stack,null);
    }
    public static int crossbowDuration(ItemStack stack) { return getChargeDuration(stack)+3; }
    public interface Duration { int getUseDuration(ItemStack stack); }
    public static boolean isCorrectToolForDrops(Item item,BlockState state) {
        return item.isCorrectToolForDrops(new ItemStack(item),state);
    }
    public static boolean isCorrectToolForDrops(ItemStack stack,BlockState state) {
        return stack.isCorrectToolForDrops(state);
    }
}
package com.hp.legacybridge.runtime.curios;

import com.google.common.collect.*;
import com.hp.legacybridge.runtime.Modifiers;
import com.hp.legacybridge.runtime.References;
import com.hp.legacybridge.runtime.cap.LazyOptional;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import top.theillusivec4.curios.api.*;
import top.theillusivec4.curios.api.event.CurioAttributeModifierEvent;
import top.theillusivec4.curios.api.type.capability.*;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.util.ICuriosHelper;

/** 旧版调用保留值和 UUID，新版回调边界使用注册表引用和资源名。 */
@SuppressWarnings({"deprecation","removal"})
public final class CuriosBridge {
    private CuriosBridge() {}

    private static <T> LazyOptional<T> legacy(Optional<T> value) {
        return value.isPresent() ? LazyOptional.of(value::get) : LazyOptional.empty();
    }
    public static LazyOptional<ICuriosItemHandler> getCuriosInventory(LivingEntity entity) {
        return legacy(CuriosApi.getCuriosInventory(entity));
    }
    public static LazyOptional<ICurio> getCurio(ItemStack stack) {
        return legacy(CuriosApi.getCurio(stack));
    }
    public static LazyOptional<ICuriosItemHandler> getCuriosHandler(ICuriosHelper helper, LivingEntity entity) {
        return legacy(helper.getCuriosHandler(entity));
    }
    public static LazyOptional<ICurio> getCurio(ICuriosHelper helper, ItemStack stack) {
        return legacy(helper.getCurio(stack));
    }
    public static LazyOptional<IItemHandlerModifiable> getEquippedCurios(ICuriosHelper helper, LivingEntity entity) {
        return legacy(helper.getEquippedCurios(entity));
    }
    public static void addPermanentSlotModifier(ICuriosItemHandler handler, String slot, UUID uuid, String name, double value, Operation operation) {
        handler.addPermanentSlotModifier(slot, Modifiers.key(uuid), value, operation);
    }
    public static void addTransientSlotModifier(ICuriosItemHandler handler, String slot, UUID uuid, String name, double value, Operation operation) {
        handler.addTransientSlotModifier(slot, Modifiers.key(uuid), value, operation);
    }
    public static void removeSlotModifier(ICuriosItemHandler handler, String slot, UUID uuid) {
        handler.removeSlotModifier(slot, Modifiers.key(uuid));
    }
    public static void removeModifier(ICurioStacksHandler handler, UUID uuid) {
        handler.removeModifier(Modifiers.key(uuid));
    }
    public static Map<UUID,AttributeModifier> getModifiers(ICurioStacksHandler handler) {
        var result = new LinkedHashMap<UUID,AttributeModifier>();
        handler.getModifiers().forEach((id,modifier) -> result.put(Modifiers.uuid(id),modifier));
        return result;
    }
    public static SlotAttribute getOrCreate(String slot) {
        return (SlotAttribute)SlotAttribute.getOrCreate(slot).value();
    }
    private static Holder<Attribute> holder(Attribute value) {
        return value instanceof SlotAttribute slot ? SlotAttribute.getOrCreate(slot.getIdentifier()) : References.wrap(value);
    }
    public static Multimap<Holder<Attribute>,AttributeModifier> wrap(Multimap<Attribute,AttributeModifier> source) {
        var result = LinkedHashMultimap.<Holder<Attribute>,AttributeModifier>create();
        source.forEach((attr,modifier) -> result.put(holder(attr),modifier));
        return result;
    }
    private static Multimap<Attribute,AttributeModifier> unwrap(Multimap<Holder<Attribute>,AttributeModifier> source) {
        var result = LinkedHashMultimap.<Attribute,AttributeModifier>create();
        source.forEach((attr,modifier) -> result.put(attr.value(),modifier));
        return result;
    }
    public static UUID getUuid(CurioAttributeModifierEvent event) { return Modifiers.uuid(event.getId()); }
    public static boolean addModifier(CurioAttributeModifierEvent event, Attribute attribute, AttributeModifier modifier) {
        return event.addModifier(holder(attribute),modifier);
    }
    public static boolean removeModifier(CurioAttributeModifierEvent event, Attribute attribute, AttributeModifier modifier) {
        return event.removeModifier(holder(attribute),modifier);
    }
    public static Collection<AttributeModifier> removeAttribute(CurioAttributeModifierEvent event, Attribute attribute) {
        return event.removeAttribute(holder(attribute));
    }
    public static Multimap<Attribute,AttributeModifier> getModifiers(CurioAttributeModifierEvent event) {
        return Multimaps.unmodifiableMultimap(unwrap(event.getModifiers()));
    }
    public static Multimap<Attribute,AttributeModifier> getOriginalModifiers(CurioAttributeModifierEvent event) {
        return Multimaps.unmodifiableMultimap(unwrap(event.getOriginalModifiers()));
    }
    public static Multimap<Attribute,AttributeModifier> getAttributeModifiers(SlotContext slot, UUID uuid, ItemStack stack) {
        return unwrap(CuriosApi.getAttributeModifiers(slot,Modifiers.key(uuid),stack));
    }
    public static void addSlotModifier(Multimap<Attribute,AttributeModifier> values, String slot, UUID uuid, double amount, Operation op) {
        values.put(getOrCreate(slot), new AttributeModifier(Modifiers.key(uuid),amount,op));
    }
    public static void addSlotModifier(ItemStack stack, String slot, String name, UUID uuid, double amount, Operation op, String type) {
        CuriosApi.addSlotModifier(stack,slot,Modifiers.key(uuid),amount,op,type);
    }
    public static void addModifier(ItemStack stack, Attribute attr, String name, UUID uuid, double amount, Operation op, String type) {
        CuriosApi.addModifier(stack,holder(attr),Modifiers.key(uuid),amount,op,type);
    }
    public static LivingEntity victim(LootContext ctx) {
        return ctx.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity entity ? entity : null;
    }
    public static net.minecraft.world.damagesource.DamageSource damage(LootContext ctx) {
        return ctx.getParamOrNull(LootContextParams.DAMAGE_SOURCE);
    }
    public static int baseLooting(SlotContext slot) {
        var wearer = slot.entity();
        var looting = wearer.level().holderLookup(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
        return EnchantmentHelper.getItemEnchantmentLevel(looting,wearer.getMainHandItem());
    }
    public static LazyOptional<ICuriosItemHandler> inventory(Entity entity) {
        return entity instanceof LivingEntity living ? getCuriosInventory(living) : LazyOptional.empty();
    }
    public static Multimap<Attribute,AttributeModifier> getAttributeModifiers(ICuriosHelper helper, SlotContext slot, UUID uuid, ItemStack stack) {
        Objects.requireNonNull(helper);
        return getAttributeModifiers(slot,uuid,stack);
    }
    public static void addSlotModifier(ICuriosHelper helper, Multimap<Attribute,AttributeModifier> values, String slot, UUID uuid, double amount, Operation op) {
        Objects.requireNonNull(helper);
        addSlotModifier(values,slot,uuid,amount,op);
    }
    public static void addSlotModifier(ICuriosHelper helper, ItemStack stack, String slot, String name, UUID uuid, double amount, Operation op, String type) {
        Objects.requireNonNull(helper);
        addSlotModifier(stack,slot,name,uuid,amount,op,type);
    }
    public static void addModifier(ICuriosHelper helper, ItemStack stack, Attribute attr, String name, UUID uuid, double amount, Operation op, String type) {
        Objects.requireNonNull(helper);
        addModifier(stack,attr,name,uuid,amount,op,type);
    }
    public static int getLootingLevel(ICurioItem item, SlotContext slot, net.minecraft.world.damagesource.DamageSource damage,
                                      LivingEntity victim, int level, ItemStack stack) {
        return EnchantmentHelper.getItemEnchantmentLevel(slot.entity().level().holderLookup(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.LOOTING),stack);
    }
    public static int getLootingLevel(ICurio curio, SlotContext slot, net.minecraft.world.damagesource.DamageSource damage,
                                      LivingEntity victim, int level) {
        return EnchantmentHelper.getItemEnchantmentLevel(slot.entity().level().holderLookup(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.LOOTING),curio.getStack());
    }
}

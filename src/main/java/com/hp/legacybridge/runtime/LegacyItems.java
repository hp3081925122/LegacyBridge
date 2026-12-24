package com.hp.legacybridge.runtime;

import com.mojang.serialization.Dynamic;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.*;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.stats.Stats;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import static net.minecraft.core.component.DataComponents.*;

/** 旧模组写入的物品仍使用 id、Count、tag 三个字段，额外保留新版独有组件。 */
public final class LegacyItems {
    private LegacyItems() {}
    private static final String EXTRAS = "legacybridge:components";
    private static final String CAPS = "legacybridge:forge_caps";
    private static final Set<DataComponentType<?>> EXPOSED = Set.of(CUSTOM_DATA,DAMAGE,REPAIR_COST,CUSTOM_MODEL_DATA,CUSTOM_NAME,LORE,POTION_CONTENTS);
    private static final Set<String> CONVERT = Set.of(
            "AttributeModifiers","CanDestroy","CanPlaceOn","HideFlags","BlockEntityTag","BlockStateTag","EntityTag","SkullOwner","pages",
            "Fireworks","Explosion","ChargedProjectiles","Items","Trim","Decorations","map","LodestonePos","Recipes","instrument","Effects");
    private static boolean needsFix(CompoundTag tag) {
        for (String key : tag.getAllKeys()) if (CONVERT.contains(key)) return true;
        var display = tag.getCompound("display");
        return display.contains("color") || display.contains("MapColor");
    }
    public static CompoundTag handlerInput(CompoundTag input) {
        var original = input.getList("Items",Tag.TAG_COMPOUND);
        CompoundTag copy = null;
        for (int i=0;i<original.size();i++) {
            var row = original.getCompound(i);
            if (!row.contains("Count")) continue;
            if (copy == null) copy = input.copy();
            var stack = of(row);
            if (stack.isEmpty()) continue;
            var translated = new CompoundTag();
            translated.putInt("Slot",row.getInt("Slot"));
            copy.getList("Items",Tag.TAG_COMPOUND).set(i,stack.save(Lookups.provider(),translated));
        }
        return copy == null ? input : copy;
    }
    public static CompoundTag handlerOutput(CompoundTag data) {
        var entries = data.getList("Items",Tag.TAG_COMPOUND);
        for (int i=0;i<entries.size();i++) {
            var row = entries.getCompound(i);
            if (row.contains("Count")) continue;
            var stack = ItemStack.parseOptional(Lookups.provider(),row);
            if (stack.isEmpty()) continue;
            var translated = new CompoundTag();
            translated.putInt("Slot",row.getInt("Slot"));
            entries.set(i,save(stack,translated));
        }
        return data;
    }
    public static CompoundTag serializeNBT(ItemStack stack) { return save(stack,new CompoundTag()); }
    public static void deserializeNBT(ItemStack stack, CompoundTag input) {
        var loaded = of(input);
        Stacks.setTag(stack, Stacks.getTag(loaded));
        stack.applyComponents(loaded.getComponentsPatch());
        if (input.contains("ForgeCaps",Tag.TAG_COMPOUND)) com.hp.legacybridge.runtime.cap.CapabilitiesBridge.reload(stack,input.getCompound("ForgeCaps"));
    }
    public static CompoundTag save(ItemStack stack, CompoundTag out) {
        com.hp.legacybridge.runtime.cap.CapabilitiesBridge.sync(stack);
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        out.putString("id", id.toString());
        out.putByte("Count", (byte)stack.getCount());
        if (stack.getCount() > Byte.MAX_VALUE) out.putInt("Count", stack.getCount());
        var tag = Stacks.getTag(stack);
        if (tag != null) {
            var data = tag.copy();
            if (data.contains(CAPS, Tag.TAG_COMPOUND)) {
                out.put("ForgeCaps",data.getCompound(CAPS));
                data.remove(CAPS);
            }
            if (!data.isEmpty() || tag.isEmpty()) out.put("tag", data);
        }
        if (!stack.isComponentsPatchEmpty()) {
            var extra = stack.getComponentsPatch().forget(EXPOSED::contains);
            if (!extra.isEmpty()) {
                var ops = Lookups.provider().createSerializationContext(NbtOps.INSTANCE);
                var encoded = DataComponentPatch.CODEC.encodeStart(ops,extra).getOrThrow();
                if (encoded instanceof CompoundTag values && !values.isEmpty()) out.put(EXTRAS,values);
            }
        }
        return out;
    }
    public static ItemStack of(CompoundTag in) {
        if (in.isEmpty()) return ItemStack.EMPTY;
        if (!in.contains("Count") && (in.contains("count") || in.contains("components")))
            return ItemStack.parseOptional(Lookups.provider(),in);
        var id = ResourceLocation.tryParse(switch (in.getString("id")) {
            case "minecraft:scute", "scute" -> "minecraft:turtle_scute";
            case "minecraft:grass", "grass" -> "minecraft:short_grass";
            default -> in.getString("id");
        });
        int amount = in.getInt("Count");
        if (id == null || amount <= 0 || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(id),amount);
        CompoundTag payload = in.getCompound("tag");
        if (in.contains(EXTRAS,Tag.TAG_COMPOUND)) {
            var ops = Lookups.provider().createSerializationContext(NbtOps.INSTANCE);
            var patch = DataComponentPatch.CODEC.parse(ops,in.getCompound(EXTRAS)).getOrThrow();
            stack.applyComponents(patch);
        } else if (!payload.isEmpty() && needsFix(payload)) {
            // 只有从旧文件读到需要升级的原版字段时才启动游戏内置数据修复器。
            var legacy = in.copy();
            legacy.putByte("Count",(byte)1);
            var converted = DataFixers.getDataFixer().update(References.ITEM_STACK,
                    new Dynamic<Tag>(NbtOps.INSTANCE,legacy),3465,SharedConstants.getCurrentVersion().getDataVersion().getVersion()).getValue();
            var parsed = ItemStack.parse(Lookups.provider(),converted);
            if (parsed.isPresent()) {
                stack = parsed.get().copyWithCount(amount);
                payload = null;
            }
        }
        if (payload != null && in.contains("tag",Tag.TAG_COMPOUND)) Stacks.setTag(stack,payload.copy());
        if (in.contains("ForgeCaps",Tag.TAG_COMPOUND)) Stacks.addTagElement(stack,CAPS,in.getCompound("ForgeCaps").copy());
        return stack;
    }

    public static CompoundTag saveAllItems(CompoundTag out, NonNullList<ItemStack> items) { return saveAllItems(out,items,true); }
    public static CompoundTag saveAllItems(CompoundTag out, NonNullList<ItemStack> items, boolean always) {
        var list = new ListTag();
        for (int i = 0; i < items.size(); ++i) {
            var stack = items.get(i);
            if (stack.isEmpty()) continue;
            var entry = save(stack,new CompoundTag());
            if (i <= 255) entry.putByte("Slot",(byte)i); else entry.putInt("Slot",i);
            list.add(entry);
        }
        if (always || !list.isEmpty()) out.put("Items",list);
        return out;
    }
    public static void loadAllItems(CompoundTag in, NonNullList<ItemStack> items) {
        var list = in.getList("Items",Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); ++i) {
            var row = list.getCompound(i);
            int index = row.contains("Slot",Tag.TAG_BYTE) ? Byte.toUnsignedInt(row.getByte("Slot")) : row.getInt("Slot");
            if (index >= 0 && index < items.size()) items.set(index,of(row));
        }
    }
    public static <T extends LivingEntity> void hurtAndBreak(ItemStack stack, int damage, T holder, Consumer<T> whenBroken) {
        if (!(holder.level() instanceof ServerLevel level) || holder.hasInfiniteMaterials() || !stack.isDamageableItem()) return;
        int delta = stack.getItem().damageItem(stack, damage, holder, ignored -> whenBroken.accept(holder));
        if (delta > 0) {
            delta = EnchantmentHelper.processDurabilityChange(level, stack, delta);
            if (delta <= 0) return;
        }
        int next = stack.getDamageValue() + delta;
        if (holder instanceof ServerPlayer player && delta != 0) CriteriaTriggers.ITEM_DURABILITY_CHANGED.trigger(player,stack,next);
        stack.setDamageValue(next);
        if (next >= stack.getMaxDamage()) {
            whenBroken.accept(holder);
            var broken = stack.getItem();
            stack.shrink(1);
            if (holder instanceof Player player) player.awardStat(Stats.ITEM_BROKEN.get(broken));
            stack.setDamageValue(0);
        }
    }
    public static void broadcastBreakEvent(LivingEntity wearer, InteractionHand hand) { broadcastBreakEvent(wearer, LivingEntity.getSlotForHand(hand)); }
    public static void broadcastBreakEvent(LivingEntity wearer, EquipmentSlot slot) { wearer.onEquippedItemBroken(wearer.getItemBySlot(slot).getItem(),slot); }
}
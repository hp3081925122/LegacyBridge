package com.hp.legacybridge.runtime;

import com.google.common.collect.MapMaker;
import java.lang.ref.WeakReference;
import java.util.*;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.component.*;
import static net.minecraft.core.component.DataComponents.*;

/**
 * 旧版返回的是可写标签。每个栈单独持有视图，写入时提交新的组件值，
 * 防止共享组件的两个栈被同时改写。嵌套列表与复合标签按对象身份追踪。
 */
public final class Stacks {
    private static final Map<ItemStack, View> VIEWS = new MapMaker().weakKeys().makeMap();
    private static final Map<Tag, WeakReference<View>> BINDINGS = new MapMaker().weakKeys().makeMap();
    private record Snapshot(CustomData custom, Integer damage, Integer repair, Unbreakable unbreakable,
                            CustomModelData model, Component name, ItemLore lore, ItemEnchantments enchants, ItemEnchantments stored,
                            net.minecraft.world.item.alchemy.PotionContents potion) {
        static Snapshot of(ItemStack stack) {
            return new Snapshot(stack.get(CUSTOM_DATA), stack.get(DAMAGE), stack.get(REPAIR_COST), stack.get(UNBREAKABLE),
                    stack.get(CUSTOM_MODEL_DATA), stack.get(CUSTOM_NAME), stack.get(LORE), stack.get(ENCHANTMENTS), stack.get(STORED_ENCHANTMENTS), stack.get(POTION_CONTENTS));
        }
        CompoundTag project() {
            CompoundTag root = custom == null ? new CompoundTag() : custom.copyTag();
            if (enchants != null && !enchants.isEmpty()) root.put("Enchantments",EnchantmentsCompat.serialize(enchants));
            if (stored != null && !stored.isEmpty()) root.put("StoredEnchantments",EnchantmentsCompat.serialize(stored));
            if (potion != null) LegacyAlchemy.project(potion,root);
            if (damage != null) root.putInt("Damage", damage);
            if (repair != null && repair != 0) root.putInt("RepairCost", repair);
            if (unbreakable != null) root.putBoolean("Unbreakable", true);
            if (model != null) root.putInt("CustomModelData", model.value());
            if (name != null || lore != null && !lore.lines().isEmpty()) {
                CompoundTag display = root.getCompound("display");
                if (name != null) display.putString("Name", Component.Serializer.toJson(name, Lookups.provider()));
                if (lore != null && !lore.lines().isEmpty()) {
                    ListTag lines = new ListTag();
                    for (var text : lore.lines()) lines.add(StringTag.valueOf(Component.Serializer.toJson(text, Lookups.provider())));
                    display.put("Lore", lines);
                }
                root.put("display", display);
            }
            return root;
        }
    }
    private static final class View {
        final WeakReference<ItemStack> owner;
        final WeakReference<View> link = new WeakReference<>(this);
        final CompoundTag root;
        Snapshot last;
        View(ItemStack stack, Snapshot snapshot, CompoundTag root) {
            this.owner = new WeakReference<>(stack); this.root = root; this.last = snapshot;
            track(root);
        }
        void track(Tag value) {
            if (value instanceof CompoundTag compound) {
                BINDINGS.put(compound, link);
                for (String key : compound.getAllKeys()) track(compound.get(key));
            } else if (value instanceof ListTag list) {
                BINDINGS.put(list, link);
                for (Tag element : list) track(element);
            }
        }
        void commit() {
            var stack = owner.get();
            if (stack == null || stack.isEmpty() || VIEWS.get(stack) != this || !last.equals(Snapshot.of(stack))) return;
            CompoundTag payload = root.copy();
            transfer(stack,payload,"Enchantments",ENCHANTMENTS,last.enchants);
            transfer(stack,payload,"StoredEnchantments",STORED_ENCHANTMENTS,last.stored);
            if (stack.has(MAX_DAMAGE)) {
                int damage = payload.getInt("Damage");
                if (!Objects.equals(last.damage, damage)) stack.setDamageValue(damage);
                payload.remove("Damage");
            }
            if (payload.contains("RepairCost") || last.repair != null) {
                int cost = Math.max(0, payload.getInt("RepairCost"));
                if (!Objects.equals(last.repair, cost)) stack.set(REPAIR_COST, cost);
                payload.remove("RepairCost");
            }
            if (payload.contains("Unbreakable") || last.unbreakable != null) {
                if (payload.getBoolean("Unbreakable") != (last.unbreakable != null))
                    update(stack, UNBREAKABLE, payload.getBoolean("Unbreakable") ? new Unbreakable(true) : null);
                payload.remove("Unbreakable");
            }
            if (payload.contains("Potion") || payload.contains("CustomPotionEffects") || payload.contains("CustomPotionColor") || last.potion!=null) {
                var current=LegacyAlchemy.parse(payload);
                if (current.equals(net.minecraft.world.item.alchemy.PotionContents.EMPTY) && stack.getItem().components().get(POTION_CONTENTS)==null)
                    current=null;
                update(stack,POTION_CONTENTS,current);
                payload.remove("Potion");
                payload.remove("CustomPotionEffects");
                payload.remove("CustomPotionColor");
            }
            if (payload.contains("CustomModelData") || last.model != null) {
                update(stack, CUSTOM_MODEL_DATA, payload.contains("CustomModelData", Tag.TAG_ANY_NUMERIC)
                        ? new CustomModelData(payload.getInt("CustomModelData")) : null);
                payload.remove("CustomModelData");
            }
            CompoundTag display = payload.getCompound("display");
            if (display.contains("Name", Tag.TAG_STRING) || last.name != null) {
                update(stack, CUSTOM_NAME, display.contains("Name", Tag.TAG_STRING) ? parse(display.getString("Name")) : null);
                display.remove("Name");
            }
            if (display.contains("Lore", Tag.TAG_LIST) || last.lore != null && !last.lore.lines().isEmpty()) {
                var lines = display.getList("Lore", Tag.TAG_STRING);
                List<Component> next = new ArrayList<>();
                for (int i = 0; i < lines.size(); i++) next.add(parse(lines.getString(i)));
                update(stack, LORE, new ItemLore(next));
                display.remove("Lore");
            }
            if (display.isEmpty() && payload.contains("display", Tag.TAG_COMPOUND)) payload.remove("display");
            CustomData.set(CUSTOM_DATA, stack, payload);
            last = Snapshot.of(stack);
            track(root);
        }
    }
    private Stacks() {}
    private static void transfer(ItemStack stack, CompoundTag payload, String name, DataComponentType<ItemEnchantments> key, ItemEnchantments old) {
        if (!payload.contains(name,Tag.TAG_LIST) && (old == null || old.isEmpty())) return;
        var elements = payload.getList(name,Tag.TAG_COMPOUND);
        // 无关字段的改写不应触发注册表访问，尤其在模组初始化时。
        if (old == null || !EnchantmentsCompat.serialize(old).equals(elements)) {
            var all = EnchantmentsCompat.deserializeEnchantments(elements);
            if (all.size() != elements.size()) throw new IllegalArgumentException("Unknown or duplicate enchantment in " + name);
            update(stack,key,EnchantmentsCompat.build(all,old));
        }
        payload.remove(name);
    }
    private static Component parse(String text) {
        try { return Objects.requireNonNullElseGet(Component.Serializer.fromJson(text, Lookups.provider()), () -> Component.literal(text)); }
        catch (RuntimeException e) { return Component.literal(text); }
    }
    private static <T> void update(ItemStack stack, DataComponentType<T> key, T value) {
        if (Objects.equals(stack.get(key), value)) return;
        if (value == null) stack.remove(key); else stack.set(key, value);
    }
    public static void changed(Tag touched) {
        var ref = BINDINGS.get(touched);
        var view = ref == null ? null : ref.get();
        if (view != null) view.commit();
    }
    private static CompoundTag read(ItemStack stack, boolean create) {
        if (stack.isEmpty()) return create ? new CompoundTag() : null;
        var existing = VIEWS.get(stack);
        var state = Snapshot.of(stack);
        if (existing != null && existing.last.equals(state)) return existing.root;
        CompoundTag root = state.project();
        if (!create && root.isEmpty()) return null;
        VIEWS.put(stack, new View(stack, state, root));
        return root;
    }
    public static CompoundTag getTag(ItemStack stack) { return read(stack, false); }
    public static CompoundTag getOrCreateTag(ItemStack stack) { return read(stack, true); }
    public static boolean hasTag(ItemStack stack) {
        CompoundTag tag = getTag(stack);
        return tag != null && !tag.isEmpty();
    }
    public static void setTag(ItemStack stack, CompoundTag tag) {
        if (stack.isEmpty()) return;
        var view = new View(stack, Snapshot.of(stack), tag == null ? new CompoundTag() : tag);
        VIEWS.put(stack, view);
        view.commit();
        if (tag == null) VIEWS.remove(stack);
    }
    public static CompoundTag getTagElement(ItemStack stack, String key) {
        var root = getTag(stack);
        return root != null && root.contains(key, Tag.TAG_COMPOUND) ? root.getCompound(key) : null;
    }
    public static CompoundTag getOrCreateTagElement(ItemStack stack, String key) {
        var root = getOrCreateTag(stack);
        if (!root.contains(key, Tag.TAG_COMPOUND)) {
            root.put(key, new CompoundTag());
            changed(root);
        }
        return root.getCompound(key);
    }
    public static void addTagElement(ItemStack stack, String key, Tag value) {
        var root = getOrCreateTag(stack);
        root.put(key, value);
        changed(root);
    }
    public static void removeTagKey(ItemStack stack, String key) {
        var root = getTag(stack);
        if (root != null && root.contains(key)) {
            root.remove(key);
            changed(root);
            if (root.isEmpty()) VIEWS.remove(stack);
        }
    }
    public static List<Component> getTooltipLines(ItemStack stack, net.minecraft.world.entity.player.Player player, net.minecraft.world.item.TooltipFlag flag) {
        return stack.getTooltipLines(net.minecraft.world.item.Item.TooltipContext.of(player == null ? null : player.level()),player,flag);
    }
    public static ItemStack setHoverName(ItemStack stack, Component name) { update(stack, CUSTOM_NAME, name); return stack; }
    public static void resetHoverName(ItemStack stack) { stack.remove(CUSTOM_NAME); }
    public static boolean hasCustomHoverName(ItemStack stack) { return stack.has(CUSTOM_NAME); }
    public static int getBaseRepairCost(ItemStack stack) { return stack.getOrDefault(REPAIR_COST, 0); }
    public static void setRepairCost(ItemStack stack, int cost) { stack.set(REPAIR_COST, Math.max(0, cost)); }
    public static boolean isEdible(ItemStack stack) { return stack.has(FOOD); }
    public static boolean isSameItemSameTags(ItemStack a, ItemStack b) { return ItemStack.isSameItemSameComponents(a, b); }
}
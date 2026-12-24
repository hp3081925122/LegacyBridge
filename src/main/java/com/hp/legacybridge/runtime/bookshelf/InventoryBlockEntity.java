package com.hp.legacybridge.runtime.bookshelf;

import com.hp.legacybridge.runtime.LegacyItems;
import com.hp.legacybridge.runtime.Lookups;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;

public abstract class InventoryBlockEntity<T extends Container> extends BaseContainerBlockEntity {
    private final T inventory;

    public InventoryBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        inventory = createInventory();
    }
    public abstract T createInventory();
    public final T getInventory() { return inventory; }

    public void dropContents(BlockState state, Level level, BlockPos pos) {
        Containers.dropContents(level, pos, inventory);
    }

    // 存档沿用旧版嵌套的 Inventory.Items，加载时使用本次世界提供的物品组件注册表。
    @Override protected void loadAdditional(CompoundTag data, HolderLookup.Provider provider) {
        super.loadAdditional(data, provider);
        if (data.contains("Inventory", Tag.TAG_COMPOUND)) {
            var items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
            var previous = Lookups.enter(provider);
            try { LegacyItems.loadAllItems(data.getCompound("Inventory"), items); }
            finally { Lookups.leave(previous); }
            setItems(items);
        }
    }
    @Override protected void saveAdditional(CompoundTag data, HolderLookup.Provider provider) {
        super.saveAdditional(data, provider);
        data.put("Inventory", ContainerHelper.saveAllItems(new CompoundTag(), getItems(), provider));
    }

    // 容器自身可能在变动回调中调用 markDirty，不能在这里再次触发容器回调。
    public void markDirty() { super.setChanged(); }
    @Override public final void setChanged() { super.setChanged(); inventory.setChanged(); }
    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) { return null; }
    @Override protected NonNullList<ItemStack> getItems() {
        return new NonNullList<>(new AbstractList<ItemStack>() {
            @Override public int size() { return inventory.getContainerSize(); }
            @Override public ItemStack get(int index) { return inventory.getItem(index); }
            @Override public ItemStack set(int index, ItemStack stack) {
                var old = get(index);
                inventory.setItem(index, stack);
                return old;
            }
        }, ItemStack.EMPTY) {};
    }
    @Override protected void setItems(NonNullList<ItemStack> items) {
        for (int i = 0; i < getContainerSize(); i++) inventory.setItem(i, i < items.size() ? items.get(i) : ItemStack.EMPTY);
    }
    @Override public final int getContainerSize() { return inventory.getContainerSize(); }
    @Override public final boolean isEmpty() { return inventory.isEmpty(); }
    @Override public final ItemStack getItem(int slot) { return inventory.getItem(slot); }
    @Override public final ItemStack removeItem(int slot, int amount) { return inventory.removeItem(slot, amount); }
    @Override public final ItemStack removeItemNoUpdate(int slot) { return inventory.removeItemNoUpdate(slot); }
    @Override public final void setItem(int slot, ItemStack item) { inventory.setItem(slot, item); }
    @Override public final int getMaxStackSize() { return inventory.getMaxStackSize(); }
    @Override public int getMaxStackSize(ItemStack stack) { return inventory.getMaxStackSize(stack); }
    @Override public final boolean stillValid(Player player) { return inventory.stillValid(player); }
    @Override public final void startOpen(Player player) { inventory.startOpen(player); }
    @Override public final void stopOpen(Player player) { inventory.stopOpen(player); }
    @Override public final boolean canPlaceItem(int slot, ItemStack stack) { return inventory.canPlaceItem(slot, stack); }
    @Override public boolean canTakeItem(Container target, int slot, ItemStack stack) { return inventory.canTakeItem(target, slot, stack); }
    @Override public final int countItem(Item item) { return inventory.countItem(item); }
    @Override public final boolean hasAnyOf(Set<Item> items) { return inventory.hasAnyOf(items); }
    @Override public final void clearContent() { inventory.clearContent(); }
}

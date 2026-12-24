package com.hp.legacybridge.runtime.bookshelf;

import java.util.stream.IntStream;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class WorldlyInventoryBlockEntity<T extends Container> extends InventoryBlockEntity<T> implements WorldlyContainer {
    private int[] slots;

    public WorldlyInventoryBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    @Override public final int[] getSlotsForFace(Direction face) {
        if (getInventory() instanceof WorldlyContainer sided) return sided.getSlotsForFace(face);
        if (slots == null || slots.length != getContainerSize()) slots = IntStream.range(0, getContainerSize()).toArray();
        return slots;
    }
    @Override public final boolean canPlaceItemThroughFace(int slot, ItemStack stack, Direction face) {
        return getInventory() instanceof WorldlyContainer sided ? sided.canPlaceItemThroughFace(slot, stack, face)
                : canPlaceItem(slot, stack) && getItem(slot).getCount() < getMaxStackSize(stack);
    }
    @Override public final boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction face) {
        return !(getInventory() instanceof WorldlyContainer sided) || sided.canTakeItemThroughFace(slot, stack, face);
    }
}

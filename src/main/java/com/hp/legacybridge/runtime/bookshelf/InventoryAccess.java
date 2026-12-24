package com.hp.legacybridge.runtime.bookshelf;

import java.util.stream.IntStream;
import net.minecraft.core.*;
import net.minecraft.world.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

public interface InventoryAccess {
    default int[] getAvailableSlots() { return getAvailableSlots(null); }
    int[] getAvailableSlots(Direction face);
    ItemStack insert(int slot, ItemStack stack, Direction face, boolean execute);
    default ItemStack insert(int slot, ItemStack stack, Direction face) { return insert(slot, stack, face, true); }
    default ItemStack insert(int slot, ItemStack stack) { return insert(slot, stack, null, true); }

    static InventoryAccess find(Level level, BlockPos pos, Direction face) {
        var state = level.getBlockState(pos);
        var entity = level.getBlockEntity(pos);
        var handler = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, state, entity, face);
        if (handler != null) return new Handler(handler);
        if (state.getBlock() instanceof WorldlyContainerHolder holder) {
            var container = holder.getContainer(state, level, pos);
            if (container != null) return new Direct(container, face);
        }
        return entity instanceof Container container ? new Direct(container, face) : null;
    }

    record Handler(IItemHandler handler) implements InventoryAccess {
        public int[] getAvailableSlots(Direction face) { return IntStream.range(0, handler.getSlots()).toArray(); }
        public ItemStack insert(int slot, ItemStack stack, Direction face, boolean execute) {
            // 旧版第四参为执行，能力接口第四参为模拟。
            return handler.insertItem(slot, stack, !execute);
        }
    }

    class Direct implements InventoryAccess {
        protected final Container internal;
        private final Direction side;

        public Direct(Container container) { this(container, null); }
        Direct(Container container, Direction side) { internal = container; this.side = side; }
        public int[] getAvailableSlots(Direction face) {
            Direction selected = face == null ? side : face;
            if (selected != null && internal instanceof WorldlyContainer sided) return sided.getSlotsForFace(selected);
            return IntStream.range(0, internal.getContainerSize()).toArray();
        }
        public ItemStack insert(int slot, ItemStack stack, Direction face, boolean execute) {
            return insert(slot, stack, face, execute, false);
        }
        public ItemStack insert(int slot, ItemStack stack, Direction face, boolean execute, boolean force) {
            if (stack.isEmpty() || slot < 0 || slot >= internal.getContainerSize()) return stack;
            Direction selected = face == null ? side : face;
            if (!force) {
                if (!internal.canPlaceItem(slot, stack)) return stack;
                if (selected != null && internal instanceof WorldlyContainer sided
                        && !sided.canPlaceItemThroughFace(slot, stack, selected)) return stack;
            }
            var previous = internal.getItem(slot);
            if (!previous.isEmpty() && !ItemStack.isSameItemSameComponents(previous, stack)) return stack;
            int limit = Math.min(internal.getMaxStackSize(stack), stack.getMaxStackSize());
            int moved = Math.min(stack.getCount(), limit - previous.getCount());
            if (moved <= 0) return stack;
            if (execute) {
                internal.setItem(slot, stack.copyWithCount(previous.getCount() + moved));
                internal.setChanged();
            }
            return moved == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - moved);
        }
    }
}

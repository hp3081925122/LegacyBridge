package com.hp.legacybridge.runtime.bookshelf;

import com.hp.legacybridge.runtime.net.Buffers;
import java.util.Collection;
import java.util.function.*;
import net.minecraft.core.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.*;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.apache.commons.lang3.function.TriFunction;

public final class Helpers {
    private Helpers() {}
    public static void updateBlockEntity(BlockEntity entity, boolean boundaryOnly) {
        if (!(entity.getLevel() instanceof ServerLevel level)) return;
        var packet = entity.getUpdatePacket();
        if (packet == null) return;
        var pos = new ChunkPos(entity.getBlockPos());
        for (var player : level.getChunkSource().chunkMap.getPlayers(pos, boundaryOnly))
            player.connection.send(packet);
    }

    public interface InventoryHelper {
        default InventoryAccess getInventory(Level level, BlockPos pos, Direction face) {
            return InventoryAccess.find(level, pos, face);
        }
        default void openMenu(ServerPlayer player, MenuProvider provider, Consumer<FriendlyByteBuf> writer) {
            if (!(player instanceof FakePlayer)) Buffers.openScreen(player, provider, writer);
        }
        default boolean hasCraftingRemainder(ItemStack stack) { return stack.hasCraftingRemainingItem(); }
        default ItemStack getCraftingRemainder(ItemStack stack) { return stack.getCraftingRemainingItem(); }
        default ItemStack damageStack(ItemStack stack, int amount, LivingEntity holder, EquipmentSlot slot) {
            if (!stack.isDamageableItem()) return stack;
            if (holder != null && slot != null) stack.hurtAndBreak(amount, holder, slot);
            else if (holder != null && holder.level() instanceof ServerLevel level)
                stack.hurtAndBreak(amount, level, holder, item -> {});
            else if (holder == null) {
                var server = ServerLifecycleHooks.getCurrentServer();
                if (server != null && server.isSameThread())
                    stack.hurtAndBreak(amount, server.overworld(), (ServerPlayer) null, item -> {});
            }
            return stack;
        }
    }

    public interface ConstructHelper {
        default <T extends BlockEntity> Supplier<BlockEntityType<T>> blockEntityType(
                BiFunction<BlockPos,BlockState,T> factory, Supplier<Collection<Block>> blocks) {
            return () -> BlockEntityType.Builder.<T>of(factory::apply, blocks.get().toArray(Block[]::new)).build(null);
        }
        default <T extends AbstractContainerMenu> MenuType<T> menuType(TriFunction<Integer,Inventory,FriendlyByteBuf,T> factory) {
            return Buffers.create(factory::apply);
        }
    }
}

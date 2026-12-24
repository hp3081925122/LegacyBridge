package com.hp.legacybridge.runtime.bookshelf;

import com.hp.legacybridge.runtime.MigrationApi;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public abstract class InventoryBlock extends BaseEntityBlock {
    public InventoryBlock(Properties properties) { super(properties); }

    // 旧版按注册实例区分花盆材质和漏斗变种，没有独立的构造参数编解码器。
    @Override protected MapCodec<? extends BaseEntityBlock> codec() { return MapCodec.unit(this); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity owner, ItemStack stack) {
        super.setPlacedBy(level, pos, state, owner, stack);
        var name = stack.get(DataComponents.CUSTOM_NAME);
        if (name != null && level.getBlockEntity(pos) instanceof BaseContainerBlockEntity entity)
            MigrationApi.setCustomName(entity, name);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!next.is(state.getBlock()) && level.getBlockEntity(pos) instanceof InventoryBlockEntity<?> entity)
            entity.dropContents(state, level, pos);
        super.onRemove(state, level, pos, next, moving);
    }
}

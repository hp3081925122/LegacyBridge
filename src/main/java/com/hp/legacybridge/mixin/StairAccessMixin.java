package com.hp.legacybridge.mixin;

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=StairBlock.class,remap=false)
public interface StairAccessMixin {
    @Mutable @Accessor("base") void legacybridge$base(Block target);
    @Mutable @Accessor("baseState") void legacybridge$state(BlockState state);
}
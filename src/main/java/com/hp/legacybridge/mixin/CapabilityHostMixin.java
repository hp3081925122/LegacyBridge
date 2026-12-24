package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.*;

@Mixin({Entity.class, ItemStack.class, BlockEntity.class, Level.class, LevelChunk.class})
public abstract class CapabilityHostMixin implements Host {
    @Unique private volatile CapabilityState legacybridge$capabilities;
    @Override public CapabilityState legacybridge$current() { return legacybridge$capabilities; }
    @Override public void legacybridge$install(CapabilityState state) { legacybridge$capabilities = state; }
}
package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.ContainerProvider;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BaseContainerBlockEntity.class)
public abstract class CapabilityContainerMixin implements ContainerProvider {}
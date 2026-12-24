package com.hp.legacybridge.mixin;

import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=EntityType.class,remap=false)
public interface FactoryAccessMixin {
    @Accessor("factory") EntityType.EntityFactory<?> legacybridge$factory();
}
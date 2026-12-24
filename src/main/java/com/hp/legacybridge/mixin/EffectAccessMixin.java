package com.hp.legacybridge.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=MobEffectInstance.class,remap=false)
public interface EffectAccessMixin {
    @Accessor("hiddenEffect") MobEffectInstance legacybridge$hidden();
}
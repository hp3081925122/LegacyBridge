package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Combat;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=LivingEntity.class, remap=false)
abstract class LivingTickMixin {
    @Inject(method="tick()V",at=@At("HEAD"),cancellable=true)
    private void legacybridge$tick(CallbackInfo ci) {
        if (Combat.tick((LivingEntity)(Object)this)) ci.cancel();
    }
}
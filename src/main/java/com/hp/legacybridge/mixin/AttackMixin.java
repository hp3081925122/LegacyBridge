package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Combat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=LivingEntity.class, remap=false)
abstract class AttackMixin {
    @Inject(method="hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",at=@At("HEAD"),cancellable=true)
    private void legacybridge$attack(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
        LivingEntity target = (LivingEntity)(Object)this;
        if (!(target instanceof Player) && Combat.attack(target,source,amount)) ci.setReturnValue(false);
    }
}
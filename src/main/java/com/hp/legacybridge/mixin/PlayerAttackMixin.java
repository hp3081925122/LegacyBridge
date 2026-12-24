package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Combat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=Player.class, remap=false)
abstract class PlayerAttackMixin {
    @Inject(method="hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",at=@At("HEAD"),cancellable=true)
    private void legacybridge$playerAttack(DamageSource source, float amount, CallbackInfoReturnable<Boolean> ci) {
        if (Combat.attack((Player)(Object)this,source,amount)) ci.setReturnValue(false);
    }
}
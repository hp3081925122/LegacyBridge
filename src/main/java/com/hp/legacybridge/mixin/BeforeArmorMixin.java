package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Combat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={LivingEntity.class,Player.class}, remap=false)
abstract class BeforeArmorMixin {
    @Inject(method="actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V",
            at=@At(value="INVOKE",target="Ljava/util/Stack;peek()Ljava/lang/Object;",ordinal=0),cancellable=true)
    private void legacybridge$beforeArmor(DamageSource source,float original,CallbackInfo ci) {
        if (Combat.beforeArmor((LivingEntity)(Object)this,source)) ci.cancel();
    }
}
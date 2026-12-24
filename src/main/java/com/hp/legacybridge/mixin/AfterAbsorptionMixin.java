package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Combat;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={LivingEntity.class,Player.class}, remap=false)
abstract class AfterAbsorptionMixin {
    // 只在写回吸收生命值之后修改实际扣血量，保留原生护甲、药水和吸收结算。
    @Inject(method="actuallyHurt(Lnet/minecraft/world/damagesource/DamageSource;F)V",
            at=@At(value="INVOKE",target="Lnet/neoforged/neoforge/common/damagesource/DamageContainer;getNewDamage()F",ordinal=3))
    private void legacybridge$afterAbsorption(DamageSource source,float original,CallbackInfo ci) {
        Combat.afterAbsorption((LivingEntity)(Object)this,source);
    }
}
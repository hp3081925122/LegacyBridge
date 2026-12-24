package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Looting;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value=LivingEntity.class,remap=false)
abstract class LootingMixin {
    @WrapMethod(method="dropAllDeathLoot")
    private void legacybridge$drops(ServerLevel level,DamageSource source,Operation<Void> original) {
        Looting.during((LivingEntity)(Object)this,source,() -> original.call(level,source));
    }
}
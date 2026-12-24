package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Entity.class)
public abstract class CapabilityEntityMixin {
    @Inject(method="saveWithoutId", at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;addAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V"))
    private void legacybridge$store(CompoundTag tag, CallbackInfoReturnable<CompoundTag> ci) {
        CapabilitiesBridge.store(this,tag);
    }
    @Inject(method="load", at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;readAdditionalSaveData(Lnet/minecraft/nbt/CompoundTag;)V"))
    private void legacybridge$restore(CompoundTag tag, CallbackInfo ci) {
        CapabilitiesBridge.restore(this,tag);
    }
    @Inject(method="remove",at=@At("RETURN"))
    private void legacybridge$remove(CallbackInfo ci) { ((Host)this).invalidateCaps(); }
    @Inject(method="unsetRemoved",at=@At("RETURN"))
    private void legacybridge$revive(CallbackInfo ci) { ((Host)this).reviveCaps(); }
}
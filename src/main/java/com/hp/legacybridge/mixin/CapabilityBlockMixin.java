package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntity.class)
public abstract class CapabilityBlockMixin {
    @Inject(method="loadAdditional", at=@At("RETURN"))
    private void legacybridge$restore(CompoundTag tag, HolderLookup.Provider context, CallbackInfo ci) {
        CapabilitiesBridge.restore(this,tag);
    }
    @Inject(method="saveAdditional", at=@At("RETURN"))
    private void legacybridge$store(CompoundTag tag, HolderLookup.Provider context, CallbackInfo ci) {
        CapabilitiesBridge.store(this,tag);
    }
    @Inject(method="setRemoved",at=@At("RETURN"))
    private void legacybridge$remove(CallbackInfo ci) { ((Host)this).invalidateCaps(); }
    @Inject(method="clearRemoved",at=@At("RETURN"))
    private void legacybridge$revive(CallbackInfo ci) { ((Host)this).reviveCaps(); }
}
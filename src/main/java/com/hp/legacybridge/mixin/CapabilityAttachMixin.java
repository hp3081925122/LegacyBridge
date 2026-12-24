package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.Host;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({Entity.class,BlockEntity.class,LevelChunk.class})
public abstract class CapabilityAttachMixin {
    @Inject(method="<init>", at=@At("RETURN"))
    private void legacybridge$gather(CallbackInfo ci) {
        ((Host)this).legacybridge$state();
    }
}
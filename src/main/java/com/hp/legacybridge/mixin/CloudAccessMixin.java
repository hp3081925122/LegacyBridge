package com.hp.legacybridge.mixin;

import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=AreaEffectCloud.class,remap=false)
public interface CloudAccessMixin {
    @Accessor("potionContents") PotionContents legacybridge$contents();
}
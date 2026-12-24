package com.hp.legacybridge.mixin;

import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=MerchantOffer.class,remap=false)
public interface OfferAccessMixin {
    @Mutable @Accessor("rewardExp") void legacybridge$rewards(boolean enabled);
}
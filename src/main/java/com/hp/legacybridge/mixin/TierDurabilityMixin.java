package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.item.Equipment;
import net.minecraft.world.item.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(value=TieredItem.class,remap=false)
abstract class TierDurabilityMixin {
    @Redirect(method="<init>",at=@At(value="INVOKE",target="Lnet/minecraft/world/item/Item$Properties;durability(I)Lnet/minecraft/world/item/Item$Properties;"))
    private static Item.Properties legacybridge$default(Item.Properties props,int uses) {
        return Equipment.tierDurability(props,uses);
    }
}
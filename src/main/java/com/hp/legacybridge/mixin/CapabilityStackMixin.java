package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.CapabilitiesBridge;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class CapabilityStackMixin {
    @Inject(method={"copy","getComponentsPatch","transmuteCopyIgnoreEmpty","getItemHolder"},at=@At("HEAD"))
    private void legacybridge$snapshot(CallbackInfoReturnable<?> ci) {
        CapabilitiesBridge.sync((ItemStack)(Object)this);
    }
    @Inject(method={"lambda$static$2(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/core/component/DataComponentPatch;",
            "lambda$static$5(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/core/component/DataComponentPatch;"},at=@At("HEAD"))
    private static void legacybridge$encode(ItemStack stack, CallbackInfoReturnable<DataComponentPatch> ci) {
        CapabilitiesBridge.sync(stack);
    }
    @Inject(method="isSameItemSameComponents",at=@At("HEAD"))
    private static void legacybridge$compare(ItemStack a, ItemStack b, CallbackInfoReturnable<Boolean> ci) {
        CapabilitiesBridge.sync(a);
        CapabilitiesBridge.sync(b);
    }
    @Inject(method="hashItemAndComponents",at=@At("HEAD"))
    private static void legacybridge$hash(ItemStack item, CallbackInfoReturnable<Integer> ci) {
        if (item != null) CapabilitiesBridge.sync(item);
    }
}
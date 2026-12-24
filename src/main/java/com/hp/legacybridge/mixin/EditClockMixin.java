package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.ui.Widgets;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=EditBox.class,remap=false)
abstract class EditClockMixin implements Widgets.Clock {
    @Shadow private long focusedTime;
    @Unique private int legacybridge$frame=-1;
    @Override public void legacybridge$tick() {
        legacybridge$frame=(Math.max(legacybridge$frame,0)+1)%12;
    }
    @Inject(method="setFocused",at=@At("RETURN"))
    private void legacybridge$focus(boolean focus,CallbackInfo ci) {
        if (focus && legacybridge$frame>=0) legacybridge$frame=0;
    }
    @ModifyExpressionValue(method="renderWidget",at=@At(value="INVOKE",target="Lnet/minecraft/Util;getMillis()J"))
    private long legacybridge$time(long now) {
        return legacybridge$frame<0 ? now : focusedTime + 50L*legacybridge$frame;
    }
}
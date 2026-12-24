package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.ui.LegacyLists;
import net.minecraft.client.gui.components.AbstractSelectionList;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=AbstractSelectionList.class,remap=false)
abstract class ListControlMixin implements LegacyLists.Control {
    @Shadow @Final @Mutable protected int itemHeight;
    @Unique private int legacybridge$window=-1;
    @Unique private int legacybridge$hidden;
    @Override public int legacybridge$screen() { return legacybridge$window; }
    @Override public void legacybridge$screen(int height) { legacybridge$window=height; }
    @Override public void legacybridge$rowHeight(int height) { itemHeight=height; }
    @Override public void legacybridge$appearance(int part,boolean visible) {
        if (visible) legacybridge$hidden&=~(1<<part);
        else legacybridge$hidden|=1<<part;
    }
    @Inject(method="renderSelection",at=@At("HEAD"),cancellable=true)
    private void legacybridge$selection(CallbackInfo ci) { if ((legacybridge$hidden&1)!=0) ci.cancel(); }
    @Inject(method="renderListBackground",at=@At("HEAD"),cancellable=true)
    private void legacybridge$background(CallbackInfo ci) { if ((legacybridge$hidden&2)!=0) ci.cancel(); }
    @Inject(method="renderListSeparators",at=@At("HEAD"),cancellable=true)
    private void legacybridge$lines(CallbackInfo ci) { if ((legacybridge$hidden&4)!=0) ci.cancel(); }
}
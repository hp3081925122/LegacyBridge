package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.ui.Layers;
import java.util.List;
import net.neoforged.neoforge.client.gui.GuiLayerManager;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=GuiLayerManager.class,remap=false)
public abstract class GuiLayersMixin {
    @Shadow @Final private List<GuiLayerManager.NamedLayer> layers;
    @Inject(method="initModdedLayers",at=@At("TAIL"))
    private void legacybridge$inspectLayers(CallbackInfo ci) { Layers.capture(layers); }
}
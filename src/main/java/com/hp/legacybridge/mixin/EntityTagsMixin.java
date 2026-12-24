package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.entity.LegacyKinds;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagLoader;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=TagLoader.class,remap=false)
abstract class EntityTagsMixin {
    @Shadow @Final private String directory;
    @Inject(method="load",at=@At("RETURN"))
    private void legacybridge$kinds(ResourceManager resources,
            CallbackInfoReturnable<Map<ResourceLocation,List<TagLoader.EntryWithSource>>> result) {
        com.hp.legacybridge.runtime.LegacyTags.include(directory,result.getReturnValue());
        LegacyKinds.include(directory,result.getReturnValue());
        com.hp.legacybridge.runtime.item.TierOrder.include(directory,result.getReturnValue());
    }
}
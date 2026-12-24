package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.entity.SpawnFactories;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=EntityType.Builder.class,remap=false)
abstract class SpawnBuilderMixin {
    @Inject(method="build",at=@At("RETURN"))
    private void legacybridge$factory(String name,CallbackInfoReturnable<EntityType<?>> result) {
        SpawnFactories.finish((EntityType.Builder<?>)(Object)this,result.getReturnValue());
    }
}
package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.recipe.LegacyRecipes;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.serialization.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=RecipeManager.class,remap=false)
abstract class RecipeContextMixin {
    @WrapOperation(method="apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at=@At(value="INVOKE",target="Lcom/mojang/serialization/Codec;parse(Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;"))
    private DataResult<?> legacybridge$parse(Codec<?> codec,DynamicOps<?> ops,Object json,Operation<DataResult<?>> original,
                                             @Local ResourceLocation id) {
        return LegacyRecipes.scoped(id,() -> original.call(codec,ops,json));
    }
}
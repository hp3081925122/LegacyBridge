package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.recipe.LegacyRecipes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=RecipeHolder.class,remap=false)
abstract class RecipeHolderMixin {
    @Inject(method="<init>",at=@At("RETURN"))
    private void legacybridge$id(ResourceLocation id,Recipe<?> recipe,CallbackInfo ci) {
        LegacyRecipes.remember(id,recipe);
    }
}
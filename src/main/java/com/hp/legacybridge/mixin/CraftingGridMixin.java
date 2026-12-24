package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.recipe.LegacyRecipes.*;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=CraftingInput.class,remap=false)
abstract class CraftingGridMixin implements Dimensions {
    @Unique private Bounds legacybridge$area;
    @Override public Bounds legacybridge$bounds() { return legacybridge$area; }
    @Override public void legacybridge$bounds(Bounds area) { legacybridge$area=area; }

    @Inject(method="ofPositioned",at=@At("RETURN"))
    private static void legacybridge$remember(int width,int height,List<ItemStack> items,
                                              CallbackInfoReturnable<CraftingInput.Positioned> callback) {
        var value=callback.getReturnValue();
        if (value.input()==CraftingInput.EMPTY || width==value.input().width() && height==value.input().height()) return;
        ((Dimensions)value.input()).legacybridge$bounds(new Bounds(width,height,value.left(),value.top()));
    }
}
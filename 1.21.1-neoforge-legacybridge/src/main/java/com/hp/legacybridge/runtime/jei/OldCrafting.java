package com.hp.legacybridge.runtime.jei;

import java.util.List;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.*;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.world.item.crafting.CraftingRecipe;

/** 旧扩展由工厂为具体配方构造，方法没有额外的配方参数。 */
@SuppressWarnings("removal")
public interface OldCrafting extends ICraftingCategoryExtension<CraftingRecipe> {
    default void onDisplayedIngredientsUpdate(List<IRecipeSlotDrawable> slots, IFocusGroup focuses) {}
    default void createRecipeExtras(IRecipeExtrasBuilder builder, ICraftingGridHelper grid, IFocusGroup focuses) {}
    default void getTooltip(ITooltipBuilder tooltip, double x, double y) { tooltip.addAll(getTooltipStrings(x,y)); }
}

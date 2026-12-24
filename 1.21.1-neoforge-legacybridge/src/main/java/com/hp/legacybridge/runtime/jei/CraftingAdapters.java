package com.hp.legacybridge.runtime.jei;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.*;
import mezz.jei.api.gui.builder.*;
import mezz.jei.api.gui.ingredient.*;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.extensions.IExtendableRecipeCategory;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.*;

/** JEI 19 按配方类注册扩展。旧工厂仍按每份配方工作，并保留谓词和回调顺序。 */
@SuppressWarnings({"unchecked","rawtypes","removal","deprecation"})
final class CraftingAdapters implements ICraftingCategoryExtension<CraftingRecipe> {
    private final Predicate<CraftingRecipe> filter;
    private final Function<CraftingRecipe,OldCrafting> factory;
    private final Map<CraftingRecipe,OldCrafting> extensions = new IdentityHashMap<>();

    private CraftingAdapters(Predicate<CraftingRecipe> filter,Function<CraftingRecipe,OldCrafting> factory) {
        this.filter = filter;
        this.factory = factory;
    }
    static IExtendableRecipeCategory view(IExtendableCraftingRecipeCategory target) {
        var type = IExtendableRecipeCategory.class;
        return (IExtendableRecipeCategory) Proxy.newProxyInstance(type.getClassLoader(),new Class<?>[]{type},(proxy,method,args) -> {
            if (method.getDeclaringClass() == Object.class) return switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                default -> target.toString();
            };
            if (method.getName().equals("addCategoryExtension")) {
                Predicate<CraftingRecipe> filter = args.length == 3 ? (Predicate<CraftingRecipe>)args[1] : value -> true;
                var factory = (Function<CraftingRecipe,OldCrafting>)args[args.length-1];
                target.addExtension((Class<? extends CraftingRecipe>)args[0],new CraftingAdapters(filter,factory));
                return null;
            }
            if (args != null) for (int i=0; i<args.length; i++) {
                if (args[i] instanceof CraftingRecipe recipe) args[i] = new RecipeHolder<>(RecipeViews.getId(recipe),recipe);
            }
            try { return method.invoke(target,args); }
            catch (InvocationTargetException error) { throw error.getCause(); }
        });
    }
    private synchronized OldCrafting forRecipe(RecipeHolder<CraftingRecipe> recipe) {
        RecipeViews.unwrap(recipe);
        return extensions.computeIfAbsent(recipe.value(),factory);
    }
    @Override public boolean isHandled(RecipeHolder<CraftingRecipe> recipe) {
        return filter.test((CraftingRecipe)RecipeViews.unwrap(recipe));
    }
    @Override public void setRecipe(RecipeHolder<CraftingRecipe> recipe,IRecipeLayoutBuilder builder,ICraftingGridHelper grid,IFocusGroup focuses) {
        forRecipe(recipe).setRecipe(builder,grid,focuses);
    }
    @Override public void onDisplayedIngredientsUpdate(RecipeHolder<CraftingRecipe> recipe,List<IRecipeSlotDrawable> slots,IFocusGroup focuses) {
        forRecipe(recipe).onDisplayedIngredientsUpdate(slots,focuses);
    }
    @Override public void createRecipeExtras(RecipeHolder<CraftingRecipe> recipe,IRecipeExtrasBuilder builder,ICraftingGridHelper grid,IFocusGroup focuses) {
        forRecipe(recipe).createRecipeExtras(builder,grid,focuses);
    }
    @Override public void getTooltip(ITooltipBuilder tooltip,RecipeHolder<CraftingRecipe> recipe,double x,double y) {
        forRecipe(recipe).getTooltip(tooltip,x,y);
    }
    @Override public void drawInfo(RecipeHolder<CraftingRecipe> recipe,int width,int height,GuiGraphics graphics,double x,double y) {
        forRecipe(recipe).drawInfo(width,height,graphics,x,y);
    }
    @Override public boolean handleInput(RecipeHolder<CraftingRecipe> recipe,double x,double y,InputConstants.Key key) {
        return forRecipe(recipe).handleInput(x,y,key);
    }
    @Override public Optional<ResourceLocation> getRegistryName(RecipeHolder<CraftingRecipe> recipe) {
        return Optional.ofNullable(forRecipe(recipe).getRegistryName()).or(() -> Optional.of(recipe.id()));
    }
    @Override public int getWidth(RecipeHolder<CraftingRecipe> recipe) { return forRecipe(recipe).getWidth(); }
    @Override public int getHeight(RecipeHolder<CraftingRecipe> recipe) { return forRecipe(recipe).getHeight(); }
}

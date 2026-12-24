package com.hp.legacybridge.runtime.jei;

import com.hp.legacybridge.runtime.Stacks;
import java.util.*;
import java.util.stream.Stream;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.drawable.IScalableDrawable;
import mezz.jei.api.helpers.IPlatformFluidHelper;
import mezz.jei.api.ingredients.subtypes.*;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.category.extensions.IExtendableRecipeCategory;
import mezz.jei.api.registration.*;
import mezz.jei.api.recipe.transfer.*;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.component.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

/** 此类只从旧插件的实际调用点加载，不参与普通模组的启动注册。 */
@SuppressWarnings({"rawtypes","unchecked","removal"})
public final class JeiBridge {
    private JeiBridge() {}

    private static final class Subtypes<T> implements ISubtypeInterpreter<T> {
        private final java.util.function.Function<T,CompoundTag> legacy;
        private final java.util.function.Function<T,DataComponentPatch> changes;
        Subtypes(java.util.function.Function<T,CompoundTag> legacy, java.util.function.Function<T,DataComponentPatch> changes) {
            this.legacy = legacy;
            this.changes = changes;
        }
        @Override public Object getSubtypeData(T stack, UidContext context) {
            var patch = changes.apply(stack);
            return patch.isEmpty() ? null : patch;
        }
        @Override public String getLegacyStringSubtypeInfo(T stack, UidContext context) {
            var tag = legacy.apply(stack);
            return tag == null || tag.isEmpty() ? "" : tag.toString();
        }
    }
    public static void useNbtForSubtypes(ISubtypeRegistration registry, Item... items) {
        var interpreter = new Subtypes<ItemStack>(Stacks::getTag,ItemStack::getComponentsPatch);
        for (Item item : items) registry.registerSubtypeInterpreter(item,interpreter);
    }
    public static void useNbtForSubtypes(ISubtypeRegistration registry, Fluid... fluids) {
        var interpreter = new Subtypes<FluidStack>(stack -> {
            var data = stack.get(DataComponents.CUSTOM_DATA);
            return data == null ? null : data.copyTag();
        },FluidStack::getComponentsPatch);
        for (Fluid fluid : fluids) registry.registerSubtypeInterpreter(NeoForgeTypes.FLUID_STACK,fluid,interpreter);
    }
    public static DataComponentPatch fluidPatch(CompoundTag data) {
        if (data == null || data.isEmpty()) return DataComponentPatch.EMPTY;
        return DataComponentPatch.builder().set(DataComponents.CUSTOM_DATA, CustomData.of(data)).build();
    }
    public static Object create(IPlatformFluidHelper helper, Fluid fluid, long amount) {
        return helper.create(fluid.builtInRegistryHolder(),amount);
    }
    public static Object create(IPlatformFluidHelper helper, Fluid fluid, long amount, CompoundTag data) {
        return helper.create(fluid.builtInRegistryHolder(),amount,fluidPatch(data));
    }
    public static IExtendableRecipeCategory getCraftingCategory(IVanillaCategoryExtensionRegistration registration) {
        return CraftingAdapters.view(registration.getCraftingCategory());
    }
    public static void addRecipes(IRecipeRegistration registration, RecipeType type, List values) {
        registration.addRecipes(type,RecipeViews.wrapAll(type,values));
    }
    public static void addRecipes(IRecipeManager manager, RecipeType type, List values) {
        manager.addRecipes(type,RecipeViews.wrapAll(type,values));
    }
    public static void hideRecipes(IRecipeManager manager, RecipeType type, Collection values) {
        manager.hideRecipes(type,RecipeViews.wrapAll(type,values));
    }
    public static void unhideRecipes(IRecipeManager manager, RecipeType type, Collection values) {
        manager.unhideRecipes(type,RecipeViews.wrapAll(type,values));
    }
    public static IRecipeTransferError transferRecipe(IRecipeTransferHandler handler, AbstractContainerMenu menu, Object recipe,
                                                       IRecipeSlotsView slots, Player player, boolean max, boolean perform) {
        var type = handler.getRecipeType();
        return handler.transferRecipe(menu,type == null ? recipe : RecipeViews.wrap(type,recipe),slots,player,max,perform);
    }
    public static Stream<?> get(IRecipeLookup<?> lookup) { return lookup.get().map(RecipeViews::unwrap); }
    public static Optional<?> createRecipeLayoutDrawable(IRecipeManager manager,IRecipeCategory category,Object recipe,IFocusGroup focus) {
        return manager.createRecipeLayoutDrawable(category,RecipeViews.wrap(category.getRecipeType(),recipe),focus);
    }
    public static Optional<?> createRecipeLayoutDrawable(IRecipeManager manager,IRecipeCategory category,Object recipe,IFocusGroup focus,
                                                         IScalableDrawable background,int border) {
        return manager.createRecipeLayoutDrawable(category,RecipeViews.wrap(category.getRecipeType(),recipe),focus,background,border);
    }
    public static Object getRecipe(IRecipeLayoutDrawable<?> drawable) { return RecipeViews.unwrap(drawable.getRecipe()); }
}

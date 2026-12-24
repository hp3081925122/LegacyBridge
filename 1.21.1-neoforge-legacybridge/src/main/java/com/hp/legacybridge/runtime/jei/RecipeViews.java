package com.hp.legacybridge.runtime.jei;

import com.google.common.collect.MapMaker;
import java.util.*;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;

/** 记录真实配方标识，不按输出物猜测。弱键按对象身份区分可产生相同物品的多份配方。 */
public final class RecipeViews {
    private static final Map<Recipe<?>,ResourceLocation> IDS = new MapMaker().weakKeys().makeMap();
    private RecipeViews() {}
    public static Object unwrap(Object value) {
        if (!(value instanceof RecipeHolder<?> holder)) return value;
        IDS.put(holder.value(),holder.id());
        return holder.value();
    }
    public static Collection<?> getRecipes(RecipeManager manager) {
        return manager.getRecipes().stream().map(RecipeViews::unwrap).toList();
    }
    public static Optional<?> byKey(RecipeManager manager, ResourceLocation id) {
        return manager.byKey(id).map(RecipeViews::unwrap);
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    public static List<?> getAllRecipesFor(RecipeManager manager, net.minecraft.world.item.crafting.RecipeType type) {
        return manager.getAllRecipesFor(type).stream().map(RecipeViews::unwrap).toList();
    }
    public static ResourceLocation getId(Recipe<?> recipe) {
        ResourceLocation key = IDS.get(recipe);
        if (key == null) {
            var connection = Minecraft.getInstance().getConnection();
            if (connection != null) for (var holder : connection.getRecipeManager().getRecipes()) unwrap(holder);
            key = IDS.get(recipe);
        }
        if (key == null) throw new IllegalArgumentException("Missing JEI recipe identity for " + recipe.getClass().getName());
        return key;
    }
    private static boolean holders(RecipeType<?> type) { return type.getRecipeClass() == RecipeHolder.class; }
    static Object wrap(RecipeType<?> type, Object value) {
        if (!holders(type) || value instanceof RecipeHolder<?>) return value;
        if (!(value instanceof Recipe<?> recipe)) throw new IllegalArgumentException("Invalid recipe for " + type.getUid());
        return new RecipeHolder<>(getId(recipe),recipe);
    }
    static List<?> wrapAll(RecipeType<?> type, Collection<?> values) {
        if (!holders(type)) return values instanceof List<?> list ? list : new ArrayList<>(values);
        return values.stream().map(value -> wrap(type,value)).toList();
    }
}

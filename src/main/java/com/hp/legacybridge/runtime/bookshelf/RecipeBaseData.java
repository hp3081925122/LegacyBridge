package com.hp.legacybridge.runtime.bookshelf;

import com.hp.legacybridge.runtime.recipe.LegacyRecipes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** 旧版数据配方由花盆等调用者自行匹配，不接受合成网格。 */
public abstract class RecipeBaseData<C extends Container> implements LegacyRecipes.Old {
    private final ResourceLocation id;
    public RecipeBaseData(ResourceLocation id) { this.id = id; }
    @Override public ResourceLocation getId() { return id; }
    @Override public boolean matches(Container input, Level level) { return false; }
    @Override public ItemStack assemble(Container input, RegistryAccess access) { return ItemStack.EMPTY; }
    @Override public boolean canCraftInDimensions(int width, int height) { return false; }
    @Override public ItemStack getResultItem(RegistryAccess access) { return ItemStack.EMPTY; }
}

package com.hp.legacybridge.runtime.recipe;

import com.google.common.collect.MapMaker;
import com.hp.legacybridge.runtime.net.Buffers;
import com.mojang.datafixers.util.Pair;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.network.*;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

/** 配方标识由实际加载条目和同步包恢复。旧配方拿到完整合成格，原生配方继续使用裁剪过的输入。 */
public final class LegacyRecipes {
    private LegacyRecipes() {}
    private static final ThreadLocal<ResourceLocation> CURRENT = new ThreadLocal<>();
    private static final Map<Recipe<?>,ResourceLocation> IDS = new MapMaker().weakKeys().makeMap();
    public static <T> T scoped(ResourceLocation id,Supplier<T> read) {
        var previous = CURRENT.get();
        CURRENT.set(id);
        try { return read.get(); }
        finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
    static ResourceLocation current() {
        return Objects.requireNonNull(CURRENT.get(),"Legacy recipe codec requires its resource identifier");
    }
    public static void remember(ResourceLocation id,Recipe<?> value) { IDS.put(value,id); }
    public interface Named { ResourceLocation getId(); }
    public static ResourceLocation getId(Recipe<?> recipe) {
        if (recipe instanceof Named named) return named.getId();
        return Objects.requireNonNull(IDS.get(recipe),"Recipe has no associated RecipeHolder");
    }

    public record Bounds(int width,int height,int left,int top) {}
    public interface Dimensions {
        Bounds legacybridge$bounds();
        void legacybridge$bounds(Bounds bounds);
    }
    private static Bounds bounds(CraftingInput input) {
        var range = ((Dimensions)input).legacybridge$bounds();
        return range == null ? new Bounds(input.width(),input.height(),0,0) : range;
    }
    private static final class Grid extends SimpleContainer implements CraftingContainer {
        private final Bounds area;
        Grid(CraftingInput input) {
            this(input,bounds(input));
        }
        Grid(CraftingInput input,Bounds area) {
            super(area.width*area.height);
            this.area = area;
            for (int y=0;y<input.height();y++) for (int x=0;x<input.width();x++)
                getItems().set((y+area.top)*area.width+x+area.left,input.getItem(x,y));
        }
        @Override public int getWidth() { return area.width; }
        @Override public int getHeight() { return area.height; }
    }
    private static NonNullList<ItemStack> crop(CraftingInput input,NonNullList<ItemStack> result) {
        var area = bounds(input);
        if (result.size()==input.size()) return result;
        var trimmed = NonNullList.withSize(input.size(),ItemStack.EMPTY);
        for (int y=0;y<input.height();y++) for (int x=0;x<input.width();x++)
            trimmed.set(y*input.width()+x,result.get((y+area.top)*area.width+x+area.left));
        return trimmed;
    }
    private static NonNullList<ItemStack> remaining(Container container) {
        var items = NonNullList.withSize(container.getContainerSize(),ItemStack.EMPTY);
        for (int i=0;i<items.size();i++) {
            var stack = container.getItem(i);
            if (stack.hasCraftingRemainingItem()) items.set(i,stack.getCraftingRemainingItem());
        }
        return items;
    }
    public static RegistryAccess access(HolderLookup.Provider context) {
        return context instanceof RegistryAccess access ? access : Buffers.access();
    }
    public interface Craft extends CraftingRecipe,Named {
        boolean matches(CraftingContainer input,Level level);
        ItemStack assemble(CraftingContainer input,RegistryAccess manager);
        ItemStack getResultItem(RegistryAccess manager);
        default NonNullList<ItemStack> getRemainingItems(CraftingContainer input) { return remaining(input); }
        default boolean matches(Container input,Level level) { return matches((CraftingContainer)input,level); }
        default ItemStack assemble(Container input,RegistryAccess registry) { return assemble((CraftingContainer)input,registry); }
        default NonNullList<ItemStack> getRemainingItems(Container input) { return getRemainingItems((CraftingContainer)input); }
        @Override default boolean matches(CraftingInput input,Level level) { return matches(new Grid(input),level); }
        @Override default ItemStack assemble(CraftingInput input,HolderLookup.Provider provider) {
            return assemble(new Grid(input),access(provider));
        }
        @Override default ItemStack getResultItem(HolderLookup.Provider provider) { return getResultItem(access(provider)); }
        @Override default NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
            return crop(input,getRemainingItems(new Grid(input)));
        }
    }
    public abstract static class Special extends CustomRecipe implements Craft {
        private final ResourceLocation id;
        protected Special(ResourceLocation id,CraftingBookCategory category) {
            super(category);
            this.id = id;
        }
        @Override public ResourceLocation getId() { return id; }
        @Override public ItemStack getResultItem(RegistryAccess registry) { return super.getResultItem(registry); }
        @Override public ItemStack getResultItem(HolderLookup.Provider provider) { return getResultItem(access(provider)); }
    }
    @FunctionalInterface public interface Factory<T extends CraftingRecipe> {
        T create(ResourceLocation id,CraftingBookCategory category);
    }
    public static class Simple<T extends CraftingRecipe> extends SimpleCraftingRecipeSerializer<T> {
        private final StreamCodec<RegistryFriendlyByteBuf,T> stream;
        public Simple(LegacyRecipes.Factory<T> factory) {
            super(category -> factory.create(current(),category));
            stream = StreamCodec.of((buf,recipe) -> {
                buf.writeResourceLocation(getId(recipe));
                CraftingBookCategory.STREAM_CODEC.encode(buf,recipe.category());
            },buf -> factory.create(buf.readResourceLocation(),CraftingBookCategory.STREAM_CODEC.decode(buf)));
        }
        @Override public StreamCodec<RegistryFriendlyByteBuf,T> streamCodec() { return stream; }
    }
    private record Wrapped(Container container) implements RecipeInput {
        @Override public int size() { return container.getContainerSize(); }
        @Override public ItemStack getItem(int pos) { return container.getItem(pos); }
    }
    public static Container container(RecipeInput input) {
        if (input instanceof Wrapped wrapped) return wrapped.container;
        if (input instanceof CraftingInput crafting) return new Grid(crafting);
        var result = new SimpleContainer(input.size());
        for (int i=0;i<input.size();i++) result.getItems().set(i,input.getItem(i));
        return result;
    }
    public interface Old extends Recipe<RecipeInput>,Named {
        boolean matches(Container input,Level level);
        ItemStack assemble(Container input,RegistryAccess manager);
        ItemStack getResultItem(RegistryAccess manager);
        default NonNullList<ItemStack> getRemainingItems(Container input) { return remaining(input); }
        @Override default boolean matches(RecipeInput input,Level level) { return matches(container(input),level); }
        @Override default ItemStack assemble(RecipeInput input,HolderLookup.Provider provider) {
            return assemble(container(input),access(provider));
        }
        @Override default ItemStack getResultItem(HolderLookup.Provider provider) { return getResultItem(access(provider)); }
        @Override default NonNullList<ItemStack> getRemainingItems(RecipeInput input) { return getRemainingItems(container(input)); }
    }
    private static RecipeInput input(RecipeType<?> type, Container container) {
        if (type == RecipeType.CRAFTING && container instanceof CraftingContainer grid) return grid.asCraftInput();
        if (type == RecipeType.SMITHING) return new SmithingRecipeInput(container.getItem(0),container.getItem(1),container.getItem(2));
        if (type==RecipeType.SMELTING || type==RecipeType.BLASTING || type==RecipeType.SMOKING
                || type==RecipeType.CAMPFIRE_COOKING || type==RecipeType.STONECUTTING) return new SingleRecipeInput(container.getItem(0));
        return new Wrapped(container);
    }
    @SuppressWarnings("unchecked")
    private static RecipeType<Recipe<RecipeInput>> type(RecipeType<?> type) { return (RecipeType<Recipe<RecipeInput>>)type; }
    public static Optional<?> getRecipeFor(RecipeManager manager,RecipeType<?> type,Container grid,Level level) {
        return manager.getRecipeFor(type(type),input(type,grid),level).map(RecipeHolder::value);
    }
    public static Optional<?> getRecipeFor(RecipeManager manager,RecipeType<?> type,Container grid,Level level,ResourceLocation id) {
        return manager.getRecipeFor(type(type),input(type,grid),level,id).map(h -> Pair.of(h.id(),h.value()));
    }
    public static List<?> getRecipesFor(RecipeManager manager,RecipeType<?> type,Container grid,Level level) {
        return manager.getRecipesFor(type(type),input(type,grid),level).stream().map(RecipeHolder::value).toList();
    }
    public static List<?> getAllRecipesFor(RecipeManager manager,RecipeType<?> type) {
        return manager.getAllRecipesFor(type(type)).stream().map(RecipeHolder::value).toList();
    }
    public static Optional<?> byKey(RecipeManager manager,ResourceLocation id) { return manager.byKey(id).map(RecipeHolder::value); }
    public static Collection<?> getRecipes(RecipeManager manager) { return manager.getRecipes().stream().map(RecipeHolder::value).toList(); }
    public static NonNullList<ItemStack> getRemainingItemsFor(RecipeManager manager,RecipeType<?> type,Container grid,Level level) {
        var source = input(type,grid);
        var result = manager.getRemainingItemsFor(type(type),source,level);
        if (source instanceof CraftingInput craft && grid instanceof CraftingContainer full && result.size()!=full.getContainerSize()) {
            var area = bounds(craft);
            var restored = NonNullList.withSize(full.getContainerSize(),ItemStack.EMPTY);
            for (int y=0;y<craft.height();y++) for (int x=0;x<craft.width();x++)
                restored.set((y+area.top)*full.getWidth()+x+area.left,result.get(y*craft.width()+x));
            return restored;
        }
        return result;
    }
    @SuppressWarnings("unchecked")
    private static Recipe<RecipeInput> recipe(Recipe<?> obj) { return (Recipe<RecipeInput>)obj; }
    public static boolean matches(Recipe<?> obj,Container grid,Level level) {
        if (obj instanceof Craft old && grid instanceof CraftingContainer craft) return old.matches(craft,level);
        if (obj instanceof Old old) return old.matches(grid,level);
        return recipe(obj).matches(input(obj.getType(),grid),level);
    }
    public static ItemStack assemble(Recipe<?> obj,Container grid,RegistryAccess access) {
        if (obj instanceof Craft old && grid instanceof CraftingContainer craft) return old.assemble(craft,access);
        if (obj instanceof Old old) return old.assemble(grid,access);
        return recipe(obj).assemble(input(obj.getType(),grid),access);
    }
    public static NonNullList<ItemStack> getRemainingItems(Recipe<?> obj,Container grid) {
        if (obj instanceof Craft old && grid instanceof CraftingContainer craft) return old.getRemainingItems(craft);
        if (obj instanceof Old old) return old.getRemainingItems(grid);
        return recipe(obj).getRemainingItems(input(obj.getType(),grid));
    }
    public static ItemStack getResultItem(Recipe<?> obj,RegistryAccess access) { return obj.getResultItem(access); }
}
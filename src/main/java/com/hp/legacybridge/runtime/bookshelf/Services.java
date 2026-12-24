package com.hp.legacybridge.runtime.bookshelf;

import com.hp.legacybridge.runtime.Loading;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.util.*;
import java.util.function.Supplier;
import net.darkhax.bookshelf.common.api.function.CachedSupplier;
import net.darkhax.bookshelf.common.api.util.IPlatformHelper;
import net.minecraft.commands.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

public final class Services {
    private Services() {}
    public static <T> T load(Class<T> type) { return net.darkhax.bookshelf.common.api.service.Services.load(type); }

    public static final IPlatformHelper PLATFORM = net.darkhax.bookshelf.common.api.service.Services.PLATFORM;
    public static final Helpers.InventoryHelper INVENTORY_HELPER = new Helpers.InventoryHelper() {};
    public static final Helpers.ConstructHelper CONSTRUCTS = new Helpers.ConstructHelper() {};
    public static final IEventHelper EVENTS = callback -> {
        if (PLATFORM.isPhysicalClient()) NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class,
                event -> callback.apply(event.getItemStack(), event.getToolTip(), event.getFlags()));
    };
    public static final ITagHelper TAGS = new ITagHelper() {
        public TagKey<Biome> biomeTag(ResourceLocation id) { return TagKey.create(Registries.BIOME, id); }
        public TagKey<DimensionType> dimensionTypeTag(ResourceLocation id) { return TagKey.create(Registries.DIMENSION_TYPE, id); }
    };
    public static final IContentLoader REGISTRIES = entries -> {
        if (!entries.blocks.isEmpty() || !entries.items.isEmpty() || !entries.blockEntities.isEmpty()
                || !entries.menus.isEmpty() || !entries.recipeTypes.isEmpty() || !entries.recipeSerializers.isEmpty()
                || entries.icon != null) {
            var bus = Loading.get().getModEventBus();
            bus.addListener(RegisterEvent.class, entries::register);
            if (PLATFORM.isPhysicalClient() && !entries.blocks.isEmpty()) ClientServices.bindLayers(entries.blocks);
        }
        if (!entries.commands.isEmpty()) NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event ->
                entries.commands.forEach(command -> command.build(event.getDispatcher(), event.getBuildContext(), event.getCommandSelection())));
        if (!entries.dataListeners.isEmpty()) NeoForge.EVENT_BUS.addListener(AddReloadListenerEvent.class,
                event -> entries.dataListeners.forEach(event::addListener));
        if (!entries.resourceListeners.isEmpty() && PLATFORM.isPhysicalClient()) ClientServices.register(entries.resourceListeners);
    };

    public interface IItemTooltipEvent { void apply(ItemStack stack, List<Component> lines, TooltipFlag flags); }
    public interface IEventHelper { void addItemTooltipListener(IItemTooltipEvent callback); }
    public interface ITagHelper {
        TagKey<Biome> biomeTag(ResourceLocation id);
        TagKey<DimensionType> dimensionTypeTag(ResourceLocation id);
    }
    public interface ICommandBuilder {
        void build(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context, Commands.CommandSelection selection);
    }
    public interface IContentLoader { void loadContent(RegistryDataProvider entries); }
    public interface IRegistryObject<T> extends Supplier<T> { ResourceLocation getRegistryName(); }
    public interface IOwnedRegistryEntries<T> extends Iterable<T> {
        String getOwner();
        <V extends T> IRegistryObject<V> add(Supplier<V> factory, String name);
        Map<ResourceLocation,T> getEntries();
        boolean isEmpty();
        @Override Iterator<T> iterator();
    }

    public static class RegistryObject<T> extends CachedSupplier<T> implements IRegistryObject<T> {
        private final ResourceLocation id;
        protected RegistryObject(ResourceLocation id, Supplier<T> factory) { super(factory); this.id = id; }
        public ResourceLocation getRegistryName() { return id; }
        public static <T> RegistryObject<T> deferred(Registry<T> registry, String owner, String path) {
            return deferred(registry, ResourceLocation.fromNamespaceAndPath(owner, path));
        }
        public static <T> RegistryObject<T> deferred(Registry<T> registry, ResourceLocation id) {
            return new RegistryObject<>(id, () -> registry.get(id));
        }
    }

    public static class Entries<T> implements IOwnedRegistryEntries<T> {
        private final String owner;
        private final Map<ResourceLocation,IRegistryObject<? extends T>> pending = new LinkedHashMap<>();
        Entries(String owner) { this.owner = owner; }
        public String getOwner() { return owner; }
        public boolean isEmpty() { return pending.isEmpty(); }
        public <V extends T> IRegistryObject<V> add(Supplier<V> factory, String name) {
            var id = ResourceLocation.fromNamespaceAndPath(owner, name);
            var entry = new RegistryObject<>(id, factory);
            if (pending.putIfAbsent(id, entry) != null) throw new IllegalArgumentException("Duplicate entry " + id);
            return entry;
        }
        public Map<ResourceLocation,T> getEntries() {
            Map<ResourceLocation,T> result = new LinkedHashMap<>();
            pending.forEach((id, entry) -> result.put(id, entry.get()));
            return Collections.unmodifiableMap(result);
        }
        public Iterator<T> iterator() { return getEntries().values().iterator(); }
    }

    public static final class RecipeTypeEntries extends Entries<RecipeType<?>> {
        public RecipeTypeEntries(String owner) { super(owner); }
        public <T extends Recipe<?>> IRegistryObject<RecipeType<T>> add(String name) {
            var id = ResourceLocation.fromNamespaceAndPath(getOwner(), name);
            return add(() -> new RecipeType<T>() {
                @Override public String toString() { return id.toString(); }
            }, name);
        }
    }

    public static class RegistryDataProvider {
        public final IOwnedRegistryEntries<Block> blocks;
        public final IOwnedRegistryEntries<Item> items;
        public final IOwnedRegistryEntries<BlockEntityType<?>> blockEntities;
        public final IOwnedRegistryEntries<MenuType<?>> menus;
        public final IOwnedRegistryEntries<RecipeSerializer<?>> recipeSerializers;
        public final RecipeTypeEntries recipeTypes;
        private boolean createBlockItems;
        private Supplier<ItemStack> icon;
        private final String owner;
        public final IOwnedRegistryEntries<ICommandBuilder> commands;
        public final IOwnedRegistryEntries<PreparableReloadListener> resourceListeners;
        public final IOwnedRegistryEntries<PreparableReloadListener> dataListeners;
        public RegistryDataProvider(String owner) {
            this.owner = owner;
            blocks = new Entries<>(owner);
            items = new Entries<>(owner);
            blockEntities = new Entries<>(owner);
            menus = new Entries<>(owner);
            recipeSerializers = new Entries<>(owner);
            recipeTypes = new RecipeTypeEntries(owner);
            commands = new Entries<>(owner);
            resourceListeners = new Entries<>(owner);
            dataListeners = new Entries<>(owner);
        }
        public String getOwner() { return owner; }
        public final RegistryDataProvider withAutoItemBlocks() { createBlockItems = true; return this; }
        public final RegistryDataProvider withItemTab(Supplier<ItemStack> icon) { this.icon = icon; return this; }

        private static <T> void register(RegisterEvent event, ResourceKey<Registry<T>> key, IOwnedRegistryEntries<T> entries) {
            if (!entries.isEmpty()) event.register(key, helper -> entries.getEntries().forEach(helper::register));
        }
        private void register(RegisterEvent event) {
            register(event, Registries.BLOCK, blocks);
            if (createBlockItems && event.getRegistryKey().equals(Registries.BLOCK)) {
                blocks.getEntries().forEach((id, block) ->
                        items.add(() -> new BlockItem(block, new Item.Properties()), id.getPath()));
            }
            register(event, Registries.ITEM, items);
            register(event, Registries.BLOCK_ENTITY_TYPE, blockEntities);
            register(event, Registries.MENU, menus);
            register(event, Registries.RECIPE_TYPE, recipeTypes);
            register(event, Registries.RECIPE_SERIALIZER, recipeSerializers);
            if (icon != null) event.register(Registries.CREATIVE_MODE_TAB, ResourceLocation.fromNamespaceAndPath(owner, "creative_tab"),
                    () -> CreativeModeTab.builder().title(Component.translatable("itemGroup." + owner + ".creative_tab"))
                            .icon(icon).displayItems((params, output) -> items.forEach(output::accept)).build());
        }
    }
}

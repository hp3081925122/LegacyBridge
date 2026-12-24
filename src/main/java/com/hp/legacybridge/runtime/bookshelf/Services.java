package com.hp.legacybridge.runtime.bookshelf;

import com.mojang.brigadier.CommandDispatcher;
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
    public static final IEventHelper EVENTS = callback -> {
        if (PLATFORM.isPhysicalClient()) NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class,
                event -> callback.apply(event.getItemStack(), event.getToolTip(), event.getFlags()));
    };
    public static final ITagHelper TAGS = new ITagHelper() {
        public TagKey<Biome> biomeTag(ResourceLocation id) { return TagKey.create(Registries.BIOME, id); }
        public TagKey<DimensionType> dimensionTypeTag(ResourceLocation id) { return TagKey.create(Registries.DIMENSION_TYPE, id); }
    };
    public static final IContentLoader REGISTRIES = entries -> {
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

    private static final class Entries<T> implements IOwnedRegistryEntries<T> {
        private final String owner;
        private final Map<ResourceLocation,IRegistryObject<? extends T>> pending = new LinkedHashMap<>();
        Entries(String owner) { this.owner = owner; }
        public String getOwner() { return owner; }
        public boolean isEmpty() { return pending.isEmpty(); }
        public <V extends T> IRegistryObject<V> add(Supplier<V> factory, String name) {
            var id = ResourceLocation.fromNamespaceAndPath(owner, name);
            var value = CachedSupplier.cache(factory);
            var entry = new IRegistryObject<V>() {
                public ResourceLocation getRegistryName() { return id; }
                public V get() { return value.get(); }
            };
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

    public static class RegistryDataProvider {
        private final String owner;
        public final IOwnedRegistryEntries<ICommandBuilder> commands;
        public final IOwnedRegistryEntries<PreparableReloadListener> resourceListeners;
        public final IOwnedRegistryEntries<PreparableReloadListener> dataListeners;
        public RegistryDataProvider(String owner) {
            this.owner = owner;
            commands = new Entries<>(owner);
            resourceListeners = new Entries<>(owner);
            dataListeners = new Entries<>(owner);
        }
        public String getOwner() { return owner; }
    }
}

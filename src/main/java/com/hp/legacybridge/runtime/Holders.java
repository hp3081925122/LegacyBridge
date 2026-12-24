package com.hp.legacybridge.runtime;

import java.util.*;
import java.util.function.*;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;

public final class Holders {
    private Holders() {}
    public static <T> LegacyTags.Manager<T> tags(Registry<T> registry) { return LegacyTags.manager(registry); }
    public static <T> net.minecraft.tags.TagKey<T> create(ResourceKey<? extends Registry<T>> registry, ResourceLocation name) {
        if (name.getNamespace().equals("forge")) name = ResourceLocation.parse(TagRoutes.tag(name.toString()));
        return net.minecraft.tags.TagKey.create(registry, name);
    }
    public static ResourceLocation getRegistryName(Registry<?> registry) { return registry.key().location(); }
    public static <T> Collection<T> getValues(Registry<T> registry) {
        return Collections.unmodifiableCollection(new AbstractCollection<>() {
            @Override public Iterator<T> iterator() { return registry.iterator(); }
            @Override public int size() { return registry.size(); }
        });
    }
    public static <T> boolean containsValue(Registry<T> registry, T value) { return registry.getResourceKey(value).isPresent(); }
    public static boolean isEmpty(Registry<?> registry) { return registry.size() == 0; }
    public static <T> Optional<Holder.Reference<T>> getHolder(Registry<T> registry, T value) {
        return registry.getResourceKey(value).flatMap(registry::getHolder);
    }
    public static <T> DeferredHolder<T, T> create(ResourceLocation id, Registry<T> registry) {
        return DeferredHolder.create(registry.key(), id);
    }
    public static <T> DeferredHolder<T, T> create(ResourceLocation id, ResourceKey<? extends Registry<T>> key, String mod) {
        return DeferredHolder.create(key, id);
    }
    public static <T> DeferredHolder<T, T> create(ResourceLocation id, ResourceLocation key, String mod) {
        return DeferredHolder.create(key, id);
    }
    public static <T> Optional<Holder<T>> getHolder(DeferredHolder<T, ?> object) {
        return object.isBound() ? Optional.of(object.getDelegate()) : Optional.empty();
    }
    public static <T> void ifPresent(DeferredHolder<T, T> object, Consumer<? super T> action) { object.asOptional().ifPresent(action); }
    public static <T> Stream<T> stream(DeferredHolder<T, T> object) { return object.asOptional().stream(); }
    public static <T, R> Optional<R> map(DeferredHolder<T, T> object, Function<? super T, ? extends R> fn) { return object.asOptional().map(fn); }
    public static <T, R> Optional<R> flatMap(DeferredHolder<T, T> object, Function<? super T, Optional<R>> fn) { return object.asOptional().flatMap(fn); }
    public static <T, R> Supplier<R> lazyMap(DeferredHolder<T, T> object, Function<? super T, ? extends R> fn) {
        return () -> object.asOptional().<R>map(fn).orElse(null);
    }
    public static <T> T orElse(DeferredHolder<T, T> object, T other) { return object.asOptional().orElse(other); }
    public static <T> T orElseGet(DeferredHolder<T, T> object, Supplier<? extends T> fallback) {
        return object.asOptional().orElseGet(fallback);
    }
    public static <T, X extends Throwable> T orElseThrow(DeferredHolder<T, T> object, Supplier<? extends X> fallback) throws X {
        return object.asOptional().orElseThrow(fallback);
    }
}
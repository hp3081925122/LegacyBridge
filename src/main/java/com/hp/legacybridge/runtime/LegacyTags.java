package com.hp.legacybridge.runtime;

import com.google.common.collect.MapMaker;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.util.RandomSource;

/** 旧标签对象允许长期缓存。每次读取都按当前注册表解析，保留重载后的正向和反向关系。 */
public final class LegacyTags {
    private LegacyTags() {}
    public interface Manager<T> extends Iterable<Tag<T>> {
        Tag<T> getTag(TagKey<T> key);
        Optional<Reverse<T>> getReverseTag(T value);
        boolean isKnownTagName(TagKey<T> key);
        Stream<Tag<T>> stream();
        Stream<TagKey<T>> getTagNames();
        TagKey<T> createTagKey(ResourceLocation location);
        TagKey<T> createOptionalTagKey(ResourceLocation location,Set<? extends Supplier<T>> defaults);
        void addOptionalTagDefaults(TagKey<T> key,Set<? extends Supplier<T>> defaults);
    }
    public interface Tag<T> extends Iterable<T> {
        TagKey<T> getKey();
        Stream<T> stream();
        boolean isEmpty();
        int size();
        boolean contains(T value);
        Optional<T> getRandomElement(RandomSource rng);
        boolean isBound();
    }
    public interface Reverse<T> {
        Stream<TagKey<T>> getTagKeys();
        boolean containsTag(TagKey<T> key);
        default boolean containsTag(Tag<T> tag) { return containsTag(tag.getKey()); }
    }
    private static final ConcurrentMap<Registry<?>,Index<?>> INDEXES=new MapMaker().weakKeys().weakValues().makeMap();
    private static final Set<Index<?>> WITH_DEFAULTS=ConcurrentHashMap.newKeySet();

    @SuppressWarnings("unchecked")
    static <T> Manager<T> manager(Registry<T> registry) {
        return (Manager<T>)INDEXES.computeIfAbsent(registry, Index::new);
    }
    public static void include(String directory,Map<ResourceLocation,List<TagLoader.EntryWithSource>> loaded) {
        for (Index<?> index:WITH_DEFAULTS) {
            if (Registries.tagsDirPath(index.registry.key()).equals(directory)) index.supply(loaded);
        }
    }
    private static final class Index<T> implements Manager<T> {
        final Registry<T> registry;
        final Map<TagKey<T>,Tag<T>> known=new ConcurrentHashMap<>();
        final Map<TagKey<T>,Set<Supplier<T>>> defaults=new ConcurrentHashMap<>();
        Index(Registry<T> registry) { this.registry=registry; }
        @Override public Tag<T> getTag(TagKey<T> key) {
            return known.computeIfAbsent(key,k -> new View<>(this,k));
        }
        @Override public Optional<Reverse<T>> getReverseTag(T value) {
            return Holders.getHolder(registry,value).map(holder -> new Backlink<>(this,value));
        }
        @Override public boolean isKnownTagName(TagKey<T> key) { return registry.getTag(key).isPresent(); }
        @Override public Stream<TagKey<T>> getTagNames() {
            return Stream.concat(registry.getTagNames(),known.keySet().stream()).distinct();
        }
        @Override public Stream<Tag<T>> stream() { return getTagNames().map(this::getTag); }
        @Override public Iterator<Tag<T>> iterator() { return stream().iterator(); }
        @Override public TagKey<T> createTagKey(ResourceLocation name) { return Holders.create(registry.key(),name); }
        @Override public TagKey<T> createOptionalTagKey(ResourceLocation name,Set<? extends Supplier<T>> values) {
            var key=createTagKey(name);
            addOptionalTagDefaults(key,values);
            return key;
        }
        @Override public void addOptionalTagDefaults(TagKey<T> key,Set<? extends Supplier<T>> values) {
            defaults.computeIfAbsent(key,k -> new CopyOnWriteArraySet<>()).addAll(values);
            WITH_DEFAULTS.add(this);
        }
        void supply(Map<ResourceLocation,List<TagLoader.EntryWithSource>> data) {
            defaults.forEach((key,values) -> data.computeIfAbsent(key.location(),id -> {
                var entries=new ArrayList<TagLoader.EntryWithSource>();
                for (var value:values) {
                    var item=value.get();
                    if (item!=null) registry.getResourceKey(item).ifPresent(k -> entries.add(
                            new TagLoader.EntryWithSource(TagEntry.optionalElement(k.location()),"legacybridge")));
                }
                return entries;
            }));
        }
    }
    private record View<T>(Index<T> index,TagKey<T> getKey) implements Tag<T> {
        private Optional<HolderSet.Named<T>> data() { return index.registry.getTag(getKey); }
        @Override public Iterator<T> iterator() { return stream().iterator(); }
        @Override public boolean isBound() { return data().isPresent(); }
        @Override public boolean isEmpty() { return size()==0; }
        @Override public int size() { return data().map(HolderSet::size).orElse(0); }
        @Override public Stream<T> stream() { return data().stream().flatMap(HolderSet::stream).map(Holder::value); }
        @Override public boolean contains(T value) {
            return value!=null && Holders.getHolder(index.registry,value).map(h -> h.is(getKey)).orElse(false);
        }
        @Override public Optional<T> getRandomElement(RandomSource rng) {
            return data().flatMap(contents -> contents.getRandomElement(rng)).map(Holder::value);
        }
    }
    private record Backlink<T>(Index<T> index,T value) implements Reverse<T> {
        @Override public Stream<TagKey<T>> getTagKeys() { return Holders.getHolder(index.registry,value).stream().flatMap(Holder::tags); }
        @Override public boolean containsTag(TagKey<T> key) {
            return Holders.getHolder(index.registry,value).map(h -> h.is(key)).orElse(false);
        }
    }
}
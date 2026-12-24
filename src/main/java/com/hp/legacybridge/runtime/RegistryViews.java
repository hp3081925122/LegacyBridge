package com.hp.legacybridge.runtime;

import com.google.common.collect.MapMaker;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Lifecycle;
import java.util.*;
import java.util.function.*;
import java.util.stream.Stream;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.*;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.neoforged.neoforge.registries.callback.RegistryCallback;
import net.neoforged.neoforge.registries.datamaps.DataMapType;

/** 保留旧静态注册表字段的对象身份。每个世界单独解析数据驱动内容，不向游戏注册表反向写入。 */
public class RegistryViews<T> implements Registry<T> {
    private final ResourceKey<? extends Registry<T>> key;
    private final Function<HolderLookup.Provider,Registry<T>> build;
    private final Map<HolderLookup.Provider,Registry<T>> snapshots=new MapMaker().weakKeys().makeMap();
    private static final List<RegistryViews<?>> VIEWS=new ArrayList<>();

    private RegistryViews(ResourceKey<? extends Registry<T>> key,Function<HolderLookup.Provider,Registry<T>> build) {
        this.key=key;
        this.build=build;
        VIEWS.add(this);
    }
    private static final class WithDefault<T> extends RegistryViews<T> implements DefaultedRegistry<T> {
        private final ResourceLocation fallback;
        WithDefault(ResourceKey<? extends Registry<T>> key,String fallback,Function<HolderLookup.Provider,Registry<T>> build) {
            super(key,build);
            this.fallback=ResourceLocation.withDefaultNamespace(fallback);
        }
        @Override public ResourceLocation getDefaultKey() { return fallback; }
    }
    @SuppressWarnings("unchecked")
    private static <T> ResourceKey<Registry<T>> castKey(ResourceKey<?> key) {
        return (ResourceKey<Registry<T>>)key;
    }
    private static final ResourceKey<Registry<EnchantmentRef>> OLD_ENCHANTMENTS=castKey(Registries.ENCHANTMENT);
    public static final Registry<EnchantmentRef> ENCHANTMENT = new RegistryViews<>(OLD_ENCHANTMENTS,
            provider -> mirror(provider,Registries.ENCHANTMENT,OLD_ENCHANTMENTS,null,h -> EnchantmentRef.of(h.key())));
    public static final DefaultedRegistry<PaintingVariant> PAINTING_VARIANT = new WithDefault<>(Registries.PAINTING_VARIANT,"kebab",
            provider -> mirror(provider,Registries.PAINTING_VARIANT,Registries.PAINTING_VARIANT,"kebab",Holder::value));
    public static final Registry<BannerPattern> BANNER_PATTERN = new RegistryViews<>(Registries.BANNER_PATTERN,
            provider -> mirror(provider,Registries.BANNER_PATTERN,Registries.BANNER_PATTERN,null,Holder::value));
    public static final DefaultedRegistry<Potion> POTION = new WithDefault<>(Registries.POTION,"empty",
            provider -> mirror(provider,Registries.POTION,Registries.POTION,"empty",Holder::value));
    private static final class Vanilla {
        static final HolderLookup.Provider DATA=VanillaRegistries.createLookup();
    }
    public static <T> HolderLookup.RegistryLookup<T> lookup(HolderLookup.Provider provider,ResourceKey<Registry<T>> key) {
        return provider.lookup(key).orElseGet(() -> Vanilla.DATA.lookupOrThrow(key));
    }
    private static <V,T> Registry<T> mirror(HolderLookup.Provider provider,ResourceKey<Registry<V>> sourceKey,
                                           ResourceKey<Registry<T>> key,String fallback,Function<Holder.Reference<V>,T> convert) {
        var source=lookup(provider,sourceKey);
        MappedRegistry<T> result=fallback==null ? new MappedRegistry<>(key,Lifecycle.stable())
                : new DefaultedMappedRegistry<>("minecraft:"+fallback,key,Lifecycle.stable(),false);
        if (key.location().equals(Registries.POTION.location())) addEmpty(result,key);
        source.listElements().forEachOrdered(holder -> result.register(ResourceKey.create(key,holder.key().location()),
                convert.apply(holder),RegistrationInfo.BUILT_IN));
        result.freeze();
        var tags=new HashMap<TagKey<T>,List<Holder<T>>>();
        // 原版的世界创建前查询器只提供元素；标签由服务器数据包加载后绑定。
        if (provider.lookup(sourceKey).isEmpty()) return result;
        source.listTags().forEach(sourceTag -> {
            var name=TagKey.create(key,sourceTag.key().location());
            List<Holder<T>> members=new ArrayList<>();
            for (var element:sourceTag) {
                element.unwrapKey().flatMap(k -> result.getHolder(k.location())).ifPresent(members::add);
            }
            tags.put(name,members);
        });
        result.bindTags(tags);
        return result;
    }
    @SuppressWarnings("unchecked")
    private static <T> void addEmpty(MappedRegistry<T> result,ResourceKey<Registry<T>> key) {
        result.register(ResourceKey.create(key,ResourceLocation.withDefaultNamespace("empty")),(T)LegacyAlchemy.EMPTY,RegistrationInfo.BUILT_IN);
    }
    public static void invalidate() { VIEWS.forEach(view -> view.snapshots.clear()); }
    private Registry<T> data() {
        var provider=Lookups.provider();
        return snapshots.computeIfAbsent(provider,build);
    }
    @Override public ResourceKey<? extends Registry<T>> key() {return key;}
    @Override public ResourceLocation getKey(T item) {return data().getKey(item);}
    @Override public Optional<ResourceKey<T>> getResourceKey(T item) {return data().getResourceKey(item);}
    @Override public int getId(T item) {return data().getId(item);}
    @Override public T get(ResourceKey<T> id) {return data().get(id);}
    @Override public T get(ResourceLocation id) {return data().get(id);}
    @Override public T byId(int id) {return data().byId(id);}
    @Override public int size() {return data().size();}
    @Override public Iterator<T> iterator() {return data().iterator();}
    @Override public Optional<RegistrationInfo> registrationInfo(ResourceKey<T> id) {return data().registrationInfo(id);}
    @Override public Lifecycle registryLifecycle() {return data().registryLifecycle();}
    @Override public Optional<Holder.Reference<T>> getAny() {return data().getAny();}
    @Override public Set<ResourceLocation> keySet() {return data().keySet();}
    @Override public Set<Map.Entry<ResourceKey<T>,T>> entrySet() {return data().entrySet();}
    @Override public Set<ResourceKey<T>> registryKeySet() {return data().registryKeySet();}
    @Override public Optional<Holder.Reference<T>> getRandom(RandomSource rng) {return data().getRandom(rng);}
    @Override public boolean containsKey(ResourceLocation id) {return data().containsKey(id);}
    @Override public boolean containsKey(ResourceKey<T> id) {return data().containsKey(id);}
    @Override public Registry<T> freeze() {data().freeze();return this;}
    @Override public Holder.Reference<T> createIntrusiveHolder(T item) {return data().createIntrusiveHolder(item);}
    @Override public Optional<Holder.Reference<T>> getHolder(int id) {return data().getHolder(id);}
    @Override public Optional<Holder.Reference<T>> getHolder(ResourceLocation id) {return data().getHolder(id);}
    @Override public Optional<Holder.Reference<T>> getHolder(ResourceKey<T> id) {return data().getHolder(id);}
    @Override public Holder<T> wrapAsHolder(T item) {return data().wrapAsHolder(item);}
    @Override public Stream<Holder.Reference<T>> holders() {return data().holders();}
    @Override public Optional<HolderSet.Named<T>> getTag(TagKey<T> name) {return data().getTag(name);}
    @Override public HolderSet.Named<T> getOrCreateTag(TagKey<T> name) {return data().getOrCreateTag(name);}
    @Override public Stream<Pair<TagKey<T>,HolderSet.Named<T>>> getTags() {return data().getTags();}
    @Override public Stream<TagKey<T>> getTagNames() {return data().getTagNames();}
    @Override public void resetTags() {data().resetTags();}
    @Override public void bindTags(Map<TagKey<T>,List<Holder<T>>> tags) {data().bindTags(tags);}
    @Override public HolderOwner<T> holderOwner() {return data().holderOwner();}
    @Override public HolderLookup.RegistryLookup<T> asLookup() {return data().asLookup();}
    @Override public boolean doesSync() {return data().doesSync();}
    @Override public int getMaxId() {return data().getMaxId();}
    @Override public void addCallback(RegistryCallback<T> callback) {data().addCallback(callback);}
    @Override public void addAlias(ResourceLocation from,ResourceLocation to) {data().addAlias(from,to);}
    @Override public ResourceLocation resolve(ResourceLocation name) {return data().resolve(name);}
    @Override public ResourceKey<T> resolve(ResourceKey<T> name) {return data().resolve(name);}
    @Override public int getId(ResourceKey<T> id) {return data().getId(id);}
    @Override public int getId(ResourceLocation id) {return data().getId(id);}
    @Override public boolean containsValue(T item) {return data().containsValue(item);}
    @Override public <A> A getData(DataMapType<T,A> type,ResourceKey<T> id) {return data().getData(type,id);}
    @Override public <A> Map<ResourceKey<T>,A> getDataMap(DataMapType<T,A> type) {return data().getDataMap(type);}
}
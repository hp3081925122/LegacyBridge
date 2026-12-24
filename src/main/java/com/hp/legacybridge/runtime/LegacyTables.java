package com.hp.legacybridge.runtime;

import java.util.*;
import java.util.stream.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/** 查询当前服务器的可重载注册表。表、谓词和物品修饰器保留各自类型及缺失值约定。 */
public final class LegacyTables {
    private LegacyTables() {}
    public record Type<T>(ResourceKey<Registry<T>> key,String directory) {
        public static final Type<LootTable> TABLE=new Type<>(Registries.LOOT_TABLE,"loot_tables");
        public static final Type<LootItemCondition> PREDICATE=new Type<>(Registries.PREDICATE,"predicates");
        public static final Type<LootItemFunction> MODIFIER=new Type<>(Registries.ITEM_MODIFIER,"item_modifiers");
        public static Stream<Type<?>> values() { return Stream.of(PREDICATE,MODIFIER,TABLE); }
    }
    public record Id<T>(Type<T> type,ResourceLocation location) {}
    public interface Resolver {
        <T> T getElement(Id<T> id);
        default <T> T getElement(Type<T> type,ResourceLocation name) { return getElement(new Id<>(type,name)); }
        default <T> Optional<T> getElementOptional(Id<T> id) { return Optional.ofNullable(getElement(id)); }
        default <T> Optional<T> getElementOptional(Type<T> type,ResourceLocation name) { return Optional.ofNullable(getElement(type,name)); }
        default LootTable getLootTable(ResourceLocation name) { return getElementOptional(Type.TABLE,name).orElse(LootTable.EMPTY); }
    }
    public static final class Data implements Resolver {
        private final HolderGetter.Provider provider;
        private final ReloadableServerRegistries.Holder registries;
        private Data(HolderGetter.Provider provider,ReloadableServerRegistries.Holder registries) {
            this.provider=provider;
            this.registries=registries;
        }
        public <T> T getElement(Id<T> id) {
            var key=id.type().key();
            return provider.lookup(key).flatMap(r -> r.get(ResourceKey.create(key,id.location()))).map(Holder::value).orElse(null);
        }
        public Collection<ResourceLocation> getKeys(Type<?> type) { return registries.getKeys(type.key()); }
    }
    public static Data getLootData(MinecraftServer server) {
        var tables=server.reloadableRegistries();
        return new Data(tables.lookup(),tables);
    }
    public static Resolver getResolver(LootContext context) {
        return new Data(context.getResolver(),context.getLevel().getServer().reloadableRegistries());
    }
    public static LootContext create(LootContext.Builder builder,ResourceLocation name) {
        return builder.create(Optional.ofNullable(name));
    }
    public static ResourceKey<LootTable> key(ResourceLocation id) {
        return id==null ? null : ResourceKey.create(Registries.LOOT_TABLE,id);
    }
    public static ResourceLocation location(ResourceKey<LootTable> key) { return key==null ? null : key.location(); }
    public static Set<ResourceLocation> all() {
        return BuiltInLootTables.all().stream().map(ResourceKey::location).collect(Collectors.toUnmodifiableSet());
    }
    public static LootContext.EntityTarget getByName(String name) {
        return switch (name) {
            case "killer" -> LootContext.EntityTarget.ATTACKER;
            case "direct_killer" -> LootContext.EntityTarget.DIRECT_ATTACKER;
            case "killer_player" -> LootContext.EntityTarget.ATTACKING_PLAYER;
            default -> LootContext.EntityTarget.getByName(name);
        };
    }
    public static String getName(LootContext.EntityTarget value) {
        return switch (value) {
            case ATTACKER -> "killer";
            case DIRECT_ATTACKER -> "direct_killer";
            case ATTACKING_PLAYER -> "killer_player";
            default -> value.getName();
        };
    }
}
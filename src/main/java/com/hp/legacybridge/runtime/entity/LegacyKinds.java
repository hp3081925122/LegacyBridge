package com.hp.legacybridge.runtime.entity;

import com.hp.legacybridge.mixin.FactoryAccessMixin;
import java.util.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.world.entity.*;

/** 保持旧类别的对象身份。能证明返回值恒定的实体同时写入新版实体标签。 */
public class LegacyKinds {
    public interface Provider { LegacyKinds getMobType(); }
    public static final LegacyKinds UNDEFINED = new LegacyKinds();
    public static final LegacyKinds UNDEAD = new LegacyKinds(EntityTypeTags.UNDEAD, EntityTypeTags.SENSITIVE_TO_SMITE,
            EntityTypeTags.INVERTED_HEALING_AND_HARM, EntityTypeTags.IGNORES_POISON_AND_REGEN);
    public static final LegacyKinds ARTHROPOD = new LegacyKinds(EntityTypeTags.ARTHROPOD, EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS);
    public static final LegacyKinds ILLAGER = new LegacyKinds(EntityTypeTags.ILLAGER);
    public static final LegacyKinds WATER = new LegacyKinds(EntityTypeTags.AQUATIC,EntityTypeTags.SENSITIVE_TO_IMPALING);
    private final List<TagKey<EntityType<?>>> keys;
    public LegacyKinds() { keys = List.of(); }
    @SafeVarargs private LegacyKinds(TagKey<EntityType<?>>... keys) { this.keys = List.of(keys); }
    private static final Map<EntityType.EntityFactory<?>, LegacyKinds> TYPES = Collections.synchronizedMap(new IdentityHashMap<>());

    public static LegacyKinds getMobType(LivingEntity entity) {
        return entity instanceof Provider provider ? provider.getMobType() : nativeKind(entity);
    }
    public static LegacyKinds nativeKind(LivingEntity entity) {
        var type = entity.getType();
        if (type.is(EntityTypeTags.UNDEAD)) return UNDEAD;
        if (type.is(EntityTypeTags.ARTHROPOD)) return ARTHROPOD;
        if (type.is(EntityTypeTags.ILLAGER)) return ILLAGER;
        if (type.is(EntityTypeTags.AQUATIC)) return WATER;
        return UNDEFINED;
    }
    public static <T extends Entity> EntityType.EntityFactory<T> track(EntityType.EntityFactory<T> factory, LegacyKinds kind) {
        TYPES.put(factory,kind);
        return factory;
    }
    public static void include(String directory,Map<ResourceLocation,List<TagLoader.EntryWithSource>> target) {
        if (TYPES.isEmpty() || !Registries.tagsDirPath(Registries.ENTITY_TYPE).equals(directory)) return;
        var registry = BuiltInRegistries.ENTITY_TYPE;
        for (var type : registry) {
            var kind = TYPES.get(((FactoryAccessMixin)(Object)type).legacybridge$factory());
            if (kind == null) continue;
            var id = registry.getKey(type);
            for (var key : kind.keys) {
                var entry = new TagLoader.EntryWithSource(TagEntry.element(id),"legacybridge");
                target.computeIfAbsent(key.location(),ignored -> new ArrayList<>()).add(0,entry);
            }
        }
    }
}
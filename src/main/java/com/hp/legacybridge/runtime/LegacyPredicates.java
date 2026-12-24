package com.hp.legacybridge.runtime;

import com.google.common.collect.MapMaker;
import com.google.gson.*;
import com.mojang.serialization.*;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.advancements.critereon.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.Vec3;

/** 将旧条件交给新版原生谓词执行，旧触发器回写时保留原字段和标签。 */
public final class LegacyPredicates {
    private LegacyPredicates() {}
    public static final NbtPredicate ANY_NBT = new NbtPredicate(new CompoundTag());
    public static final ItemPredicate ANY_ITEM = ItemPredicate.Builder.item().build();
    public static final LocationPredicate ANY_LOCATION = LocationPredicate.Builder.location().build();
    public static final EntityPredicate ANY_ENTITY = EntityPredicate.Builder.entity().build();
    private static final ThreadLocal<RegistryOps<JsonElement>> CURRENT = new ThreadLocal<>();
    // 相同内容的两个条件可能来自不同版本的字段，按实例区分且不阻止资源重载后回收。
    private static final Map<Object, JsonElement> SOURCES = new MapMaker().weakKeys().makeMap();

    static <T> T withOps(DynamicOps<?> target, Supplier<T> action) {
        if (!(target instanceof RegistryOps<?> registry)) return action.get();
        var previous = CURRENT.get();
        CURRENT.set(registry.withParent(JsonOps.INSTANCE));
        try { return action.get(); }
        finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
    }

    private static RegistryOps<JsonElement> ops() {
        var current = CURRENT.get();
        return current != null ? current : Lookups.provider().createSerializationContext(JsonOps.INSTANCE);
    }

    private static boolean absent(JsonElement value) { return value == null || value.isJsonNull(); }

    private static <T> T parse(JsonElement source, Codec<T> codec, T any, java.util.function.Consumer<JsonObject> convert) {
        if (absent(source)) return any;
        var copy = source.deepCopy().getAsJsonObject();
        convert.accept(copy);
        var result = codec.parse(ops(), copy).getOrThrow(JsonParseException::new);
        SOURCES.put(result, source.deepCopy());
        return result;
    }

    private static <T> JsonElement write(T value, Codec<T> codec, T any) {
        if (value == any) return JsonNull.INSTANCE;
        var source = SOURCES.get(value);
        return source == null ? codec.encodeStart(ops(), value).getOrThrow(JsonParseException::new) : source.deepCopy();
    }

    public static NbtPredicate nbt(JsonElement value) {
        return absent(value) ? ANY_NBT : NbtPredicate.CODEC.parse(JsonOps.INSTANCE, value).getOrThrow(JsonParseException::new);
    }
    public static JsonElement serializeToJson(NbtPredicate value) {
        return value == ANY_NBT ? JsonNull.INSTANCE : new JsonPrimitive(value.tag().toString());
    }
    public static boolean matches(NbtPredicate test, Tag tag) { return test == ANY_NBT || test.matches(tag); }
    public static boolean matches(NbtPredicate test, ItemStack stack) { return test == ANY_NBT || test.matches(Stacks.getTag(stack)); }
    public static boolean matches(NbtPredicate test, Entity entity) { return test == ANY_NBT || test.matches(entity); }

    public static ItemPredicate item(JsonElement value) {
        return parse(value, ItemPredicate.CODEC, ANY_ITEM, LegacyPredicates::upgradeItem);
    }
    public static LocationPredicate location(JsonElement value) {
        return parse(value, LocationPredicate.CODEC, ANY_LOCATION, LegacyPredicates::upgradeLocation);
    }
    public static EntityPredicate entity(JsonElement value) {
        return parse(value, EntityPredicate.CODEC, ANY_ENTITY, LegacyPredicates::upgradeEntity);
    }
    public static JsonElement serializeToJson(ItemPredicate value) { return write(value, ItemPredicate.CODEC, ANY_ITEM); }
    public static JsonElement serializeToJson(LocationPredicate value) { return write(value, LocationPredicate.CODEC, ANY_LOCATION); }
    public static JsonElement serializeToJson(EntityPredicate value) { return write(value, EntityPredicate.CODEC, ANY_ENTITY); }

    public static boolean matches(EntityPredicate test, ServerLevel level, Vec3 position, Entity target) {
        return test == ANY_ENTITY || test.matches(level, position, target);
    }
    public static boolean matches(EntityPredicate test, ServerPlayer player, Entity target) {
        return test == ANY_ENTITY || test.matches(player, target);
    }

    public static MinMaxBounds.Ints ints(JsonElement value) {
        return absent(value) ? MinMaxBounds.Ints.ANY : MinMaxBounds.Ints.CODEC.parse(JsonOps.INSTANCE, value).getOrThrow(JsonParseException::new);
    }
    public static MinMaxBounds.Doubles doubles(JsonElement value) {
        return absent(value) ? MinMaxBounds.Doubles.ANY : MinMaxBounds.Doubles.CODEC.parse(JsonOps.INSTANCE, value).getOrThrow(JsonParseException::new);
    }
    public static Number getMin(MinMaxBounds<?> value) { return value.min().orElse(null); }
    public static Number getMax(MinMaxBounds<?> value) { return value.max().orElse(null); }
    public static JsonElement serializeToJson(MinMaxBounds.Ints value) {
        return value.isAny() ? JsonNull.INSTANCE : MinMaxBounds.Ints.CODEC.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
    }
    public static JsonElement serializeToJson(MinMaxBounds.Doubles value) {
        return value.isAny() ? JsonNull.INSTANCE : MinMaxBounds.Doubles.CODEC.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
    }

    public static LocationPredicate inDimension(ResourceKey<Level> key) {
        return LocationPredicate.Builder.inDimension(key).build();
    }
    public static LocationPredicate atYLocation(MinMaxBounds.Doubles range) {
        return LocationPredicate.Builder.atYLocation(range).build();
    }
    public static LocationPredicate inBiome(ResourceKey<Biome> key) { return keyed("biome", key); }
    public static LocationPredicate inStructure(ResourceKey<Structure> key) { return keyed("structure", key); }
    private static LocationPredicate keyed(String name, ResourceKey<?> key) {
        var data = new JsonObject();
        data.addProperty(name, key.location().toString());
        return location(data);
    }

    private static void put(JsonObject data, String name, JsonElement value) {
        if (data.has(name)) throw new JsonParseException("Conflicting legacy predicate constraint: " + name);
        data.add(name, value);
    }

    private static void rename(JsonObject data, String old, String name) {
        if (data.has(old)) put(data, name, data.remove(old));
    }

    private static void tag(JsonObject data, String name) {
        if (data.has("tag")) put(data, name, new JsonPrimitive("#" + data.remove("tag").getAsString()));
    }

    private static void upgradeItem(JsonObject data) {
        data.entrySet().removeIf(entry -> entry.getValue().isJsonNull());
        if (data.has("type") || data.has("data"))
            throw new JsonParseException("Unsupported custom or legacy metadata item predicate: " + data);
        tag(data, "items");
        var sub = data.has("predicates") ? data.getAsJsonObject("predicates") : new JsonObject();
        var damage = new JsonObject();
        if (data.has("durability")) damage.add("durability", data.remove("durability"));
        if (data.has("nbt")) {
            var tag = nbt(data.remove("nbt")).tag();
            // 旧版损耗和剩余耐久是两个独立约束，新版由同一个组件条件同时检查。
            if (tag.get("Damage") instanceof IntTag amount) {
                damage.addProperty("damage", amount.getAsInt());
                tag.remove("Damage");
            }
            if (!tag.isEmpty()) put(sub, "minecraft:custom_data", new JsonPrimitive(tag.toString()));
        }
        if (damage.size() > 0) put(sub, "minecraft:damage", damage);
        if (data.has("potion")) put(sub, "minecraft:potion_contents", data.remove("potion"));
        for (String key : new String[]{"enchantments", "stored_enchantments"}) {
            if (!data.has(key)) continue;
            var entries = data.remove(key).getAsJsonArray();
            if (entries.size() == 0) continue;
            for (var entry : entries) {
                var enchant = entry.getAsJsonObject();
                enchant.entrySet().removeIf(e -> e.getValue().isJsonNull());
                rename(enchant, "enchantment", "enchantments");
            }
            put(sub, "minecraft:" + key, entries);
        }
        if (sub.size() > 0) data.add("predicates", sub);
    }

    private static void upgradeLocation(JsonObject data) {
        data.entrySet().removeIf(entry -> entry.getValue().isJsonNull());
        rename(data, "biome", "biomes");
        rename(data, "structure", "structures");
        if (data.has("position")) data.getAsJsonObject("position").entrySet().removeIf(e -> e.getValue().isJsonNull());
        if (data.has("block")) {
            var block = data.getAsJsonObject("block");
            block.entrySet().removeIf(e -> e.getValue().isJsonNull());
            tag(block, "blocks");
        }
        if (data.has("fluid")) {
            var fluid = data.getAsJsonObject("fluid");
            fluid.entrySet().removeIf(e -> e.getValue().isJsonNull());
            rename(fluid, "fluid", "fluids");
            tag(fluid, "fluids");
        }
    }

    static JsonElement player(JsonElement value) {
        if (!value.isJsonObject()) return value;
        var data = value.getAsJsonObject().deepCopy();
        upgradeEntity(data);
        return data;
    }

    private static void upgradeEntity(JsonObject data) {
        data.entrySet().removeIf(entry -> entry.getValue().isJsonNull());
        for (String key : new String[]{"location", "stepping_on"})
            if (data.has(key)) upgradeLocation(data.getAsJsonObject(key));
        for (String key : new String[]{"vehicle", "passenger", "targeted_entity"})
            if (data.has(key)) upgradeEntity(data.getAsJsonObject(key));
        if (data.has("equipment")) {
            var equipment = data.getAsJsonObject("equipment");
            equipment.entrySet().removeIf(e -> e.getValue().isJsonNull());
            for (var entry : equipment.entrySet()) upgradeItem(entry.getValue().getAsJsonObject());
        }
    }
}

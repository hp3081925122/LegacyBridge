package com.hp.legacybridge.runtime;

import com.google.gson.*;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.*;
import java.util.*;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.CriterionTriggerInstance;
import net.minecraft.advancements.critereon.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.RegisterEvent;

/** 使用新版原生的玩家监听和条件验证，保留旧触发器的读写回调。 */
public final class LegacyCriteria {
    private LegacyCriteria() {}
    public static final ContextAwarePredicate ANY = ContextAwarePredicate.create();

    public static void publish(RegisterEvent event, Trigger<?> value) {
        ResourceLocation id = value.getId();
        var existing = BuiltInRegistries.TRIGGER_TYPES.get(id);
        if (existing == value) return;
        if (existing != null) throw new IllegalStateException("Conflicting legacy criterion " + id);
        event.register(Registries.TRIGGER_TYPE, id, () -> value);
    }

    public static CriterionTrigger<?> registered(CriterionTrigger<?> value) {
        if (!(value instanceof Trigger<?> trigger) || BuiltInRegistries.TRIGGER_TYPES.get(trigger.getId()) != trigger)
            throw new IllegalStateException("Legacy criterion was not registered during RegisterEvent: " + value);
        return value;
    }

    public static final class ReadContext {
        private final DynamicOps<?> ops;
        private ReadContext(DynamicOps<?> ops) { this.ops = ops; }
        private <V> ContextAwarePredicate decode(DynamicOps<V> target, JsonElement json) {
            return EntityPredicate.ADVANCEMENT_CODEC.parse(target, JsonOps.INSTANCE.convertTo(target, LegacyPredicates.player(json)))
                    .getOrThrow(JsonParseException::new);
        }
        public static ContextAwarePredicate fromJson(JsonObject obj, String key, ReadContext context) {
            var value = obj.get(key);
            return value == null || value.isJsonNull() ? ANY : context.decode(context.ops, value);
        }
    }

    public static final class WriteContext {
        public static final WriteContext INSTANCE = new WriteContext(JsonOps.INSTANCE);
        private final DynamicOps<?> ops;
        private WriteContext(DynamicOps<?> ops) { this.ops = ops; }
        public static JsonElement toJson(ContextAwarePredicate predicate, WriteContext context) {
            return predicate == ANY ? JsonNull.INSTANCE : context.encode(context.ops, predicate);
        }
        private <V> JsonElement encode(DynamicOps<V> target, ContextAwarePredicate predicate) {
            var value = EntityPredicate.ADVANCEMENT_CODEC.encodeStart(target, predicate).getOrThrow();
            return target.convertTo(JsonOps.INSTANCE, value);
        }
    }

    public abstract static class Instance implements SimpleCriterionTrigger.SimpleInstance {
        private final ResourceLocation criterion;
        private final ContextAwarePredicate predicate;
        protected Instance(ResourceLocation id, ContextAwarePredicate player) {
            criterion = id;
            predicate = player == null ? ANY : player;
        }
        public ResourceLocation getCriterion() { return criterion; }
        protected ContextAwarePredicate getPlayerPredicate() { return predicate; }
        @Override public Optional<ContextAwarePredicate> player() {
            return predicate == ANY ? Optional.empty() : Optional.of(predicate);
        }
        public JsonObject serializeToJson(WriteContext context) {
            var data = new JsonObject();
            if (predicate != ANY) data.add("player", context.encode(context.ops, predicate));
            return data;
        }
    }

    // 保留旧接口返回 CriterionTriggerInstance 的擦除签名，供编译器为协变返回值生成桥接方法。
    public interface Reader<T extends CriterionTriggerInstance> {
        T createInstance(JsonObject data, ReadContext context);
    }

    public abstract static class Trigger<T extends Instance> extends SimpleCriterionTrigger<T> implements Reader<T> {
        private final Codec<T> codec = new Codec<>() {
            @Override public <V> DataResult<Pair<T,V>> decode(DynamicOps<V> ops, V input) {
                try {
                    JsonObject data = ops.convertTo(JsonOps.INSTANCE, input).getAsJsonObject();
                    var instance = LegacyPredicates.withOps(ops, () -> Objects.requireNonNull(createInstance(data, new ReadContext(ops))));
                    return DataResult.success(Pair.of(instance, ops.empty()));
                } catch (RuntimeException e) {
                    return DataResult.error(() -> "Invalid legacy criterion " + getId() + ": " + e);
                }
            }
            @Override public <V> DataResult<V> encode(T value, DynamicOps<V> ops, V prefix) {
                try {
                    JsonObject data = LegacyPredicates.withOps(ops, () -> value.serializeToJson(new WriteContext(ops)));
                    V converted = JsonOps.INSTANCE.convertTo(ops, data);
                    return ops.getMap(converted).flatMap(map -> ops.mergeToMap(prefix, map));
                } catch (RuntimeException e) {
                    return DataResult.error(() -> "Cannot encode legacy criterion " + getId() + ": " + e);
                }
            }
        };
        public abstract ResourceLocation getId();
        protected abstract T createInstance(JsonObject data, ContextAwarePredicate player, ReadContext context);
        @Override public final T createInstance(JsonObject data, ReadContext context) {
            return createInstance(data, ReadContext.fromJson(data, "player", context), context);
        }
        @Override public Codec<T> codec() { return codec; }
    }
}

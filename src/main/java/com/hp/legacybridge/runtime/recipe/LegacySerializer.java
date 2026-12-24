package com.hp.legacybridge.runtime.recipe;

import com.google.common.collect.MapMaker;
import com.google.gson.*;
import com.mojang.serialization.*;
import java.util.*;
import java.util.stream.Stream;
import net.minecraft.network.*;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.*;

/** 旧序列化器的网络载荷保持原样，另行传递旧解码器需要的资源标识。 */
public interface LegacySerializer extends RecipeSerializer<Recipe<?>> {
    Recipe<?> fromJson(ResourceLocation id, JsonObject body);
    Recipe<?> fromNetwork(ResourceLocation id, FriendlyByteBuf buffer);
    void toNetwork(FriendlyByteBuf buffer, Recipe<?> recipe);

    @Override default MapCodec<Recipe<?>> codec() { return new Adapter(this); }
    @Override default StreamCodec<RegistryFriendlyByteBuf,Recipe<?>> streamCodec() {
        return StreamCodec.of((buffer,recipe) -> {
            buffer.writeResourceLocation(LegacyRecipes.getId(recipe));
            toNetwork(buffer,recipe);
        },buffer -> {
            var id = buffer.readResourceLocation();
            return LegacyRecipes.scoped(id,() -> Objects.requireNonNull(fromNetwork(id,buffer),"No recipe for " + id));
        });
    }

    final class Adapter extends MapCodec<Recipe<?>> {
        private static final Map<Recipe<?>,JsonObject> SOURCES = new MapMaker().weakKeys().makeMap();
        private final LegacySerializer serializer;
        Adapter(LegacySerializer serializer) { this.serializer=serializer; }
        @Override public <T> Stream<T> keys(DynamicOps<T> ops) { return Stream.empty(); }
        @Override public <T> DataResult<Recipe<?>> decode(DynamicOps<T> ops,MapLike<T> input) {
            var id=LegacyRecipes.current();
            var data=new JsonObject();
            try {
                input.entries().forEach(entry -> data.add(ops.getStringValue(entry.getFirst()).getOrThrow(),
                        ops.convertTo(JsonOps.INSTANCE,entry.getSecond())));
                var value=Objects.requireNonNull(serializer.fromJson(id,data.deepCopy()),"No recipe for "+id);
                SOURCES.put(value,data);
                return DataResult.success(value);
            } catch (RuntimeException e) {
                return DataResult.error(() -> "Cannot parse legacy recipe "+id+": "+e);
            }
        }
        @Override public <T> RecordBuilder<T> encode(Recipe<?> recipe,DynamicOps<T> ops,RecordBuilder<T> output) {
            var source=SOURCES.get(recipe);
            if (source==null) return output.withErrorsFrom(DataResult.error(() -> "Legacy recipe has no JSON source"));
            for (var entry:source.entrySet()) if (!entry.getKey().equals("type"))
                output.add(entry.getKey(),JsonOps.INSTANCE.convertTo(ops,entry.getValue()));
            return output;
        }
    }
}
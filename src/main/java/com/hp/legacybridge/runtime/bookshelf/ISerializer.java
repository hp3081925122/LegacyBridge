package com.hp.legacybridge.runtime.bookshelf;

import com.google.gson.*;
import io.netty.handler.codec.DecoderException;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;

/** 集合长度沿用旧协议的四字节整数，集合按输入顺序去重。 */
public interface ISerializer<T> {
    T fromJSON(JsonElement value);
    JsonElement toJSON(T value);
    T fromNBT(Tag tag);
    Tag toNBT(T value);
    T fromByteBuf(FriendlyByteBuf buf);
    void toByteBuf(FriendlyByteBuf buf, T value);

    private static JsonElement require(JsonObject obj, String key) {
        if (!obj.has(key)) throw new JsonParseException("Missing property " + key);
        return obj.get(key);
    }
    default T fromJSON(JsonObject obj, String key) { return fromJSON(require(obj, key)); }
    default T fromJSON(JsonObject obj, String key, T fallback) { return obj.has(key) ? fromJSON(obj, key) : fallback; }
    default T fromJSON(JsonObject obj, String key, Supplier<T> fallback) { return obj.has(key) ? fromJSON(obj, key) : fallback.get(); }
    default T fromJSONNullable(JsonObject obj, String key) { return obj.has(key) ? fromJSON(obj, key) : null; }
    default Optional<T> fromJSONOptional(JsonObject obj, String key) { return Optional.ofNullable(fromJSONNullable(obj, key)); }
    default void toJSON(JsonObject obj, String key, T value) { obj.add(key, toJSON(value)); }
    default void toJSONOptional(JsonObject obj, String key, Optional<T> value) { value.ifPresent(v -> toJSON(obj, key, v)); }

    private <C extends Collection<T>> C decode(JsonElement data, C result) {
        if (data.isJsonArray()) data.getAsJsonArray().forEach(e -> result.add(fromJSON(e)));
        else result.add(fromJSON(data));
        return result;
    }
    private JsonArray encode(Collection<T> values) {
        JsonArray out = new JsonArray();
        values.forEach(v -> out.add(toJSON(v)));
        return out;
    }
    default List<T> fromJSONList(JsonElement data) { return decode(data, new ArrayList<>()); }
    default List<T> fromJSONList(JsonObject obj, String key) { return fromJSONList(require(obj, key)); }
    default List<T> fromJSONList(JsonObject obj, String key, List<T> fallback) {
        return obj.has(key) ? fromJSONList(obj, key) : fallback;
    }
    default Set<T> fromJSONSet(JsonElement data) { return decode(data, new LinkedHashSet<>()); }
    default Set<T> fromJSONSet(JsonObject obj, String key) { return fromJSONSet(require(obj, key)); }
    default JsonElement toJSONSet(Set<T> values) { return encode(values); }
    default JsonElement toJSONList(List<T> values) { return encode(values); }
    default void toJSONList(JsonObject obj, String key, List<T> values) { obj.add(key, toJSONList(values)); }
    default void toJSONSet(JsonObject obj, String key, Set<T> values) { obj.add(key, toJSONSet(values)); }

    default T fromNBT(CompoundTag obj, String key) {
        if (!obj.contains(key)) throw new IllegalArgumentException("Missing NBT tag " + key);
        return fromNBT(obj.get(key));
    }
    default T fromNBT(CompoundTag obj, String key, T fallback) {
        return obj != null && obj.contains(key) ? fromNBT(obj, key) : fallback;
    }
    default void toNBT(CompoundTag obj, String key, T value) { obj.put(key, toNBT(value)); }

    private <C extends Collection<T>> C read(FriendlyByteBuf buf, C result) {
        int count = buf.readInt();
        if (count < 0 || count > 1_048_576) throw new DecoderException("Invalid Bookshelf collection size " + count);
        for (int i = 0; i < count; i++) result.add(fromByteBuf(buf));
        return result;
    }
    private void write(FriendlyByteBuf buf, Collection<T> values) {
        buf.writeInt(values.size());
        values.forEach(v -> toByteBuf(buf, v));
    }
    default List<T> fromByteBufList(FriendlyByteBuf buf) { return read(buf, new ArrayList<>()); }
    default void toByteBufList(FriendlyByteBuf buf, List<T> values) { write(buf, values); }
    default Set<T> readByteBufSet(FriendlyByteBuf buf) { return read(buf, new LinkedHashSet<>()); }
    default void writeByteBufSet(FriendlyByteBuf buf, Set<T> values) { write(buf, values); }
    default T fromByteBufNullable(FriendlyByteBuf buf) { return buf.readBoolean() ? fromByteBuf(buf) : null; }
    default void toByteBufNullable(FriendlyByteBuf buf, T value) {
        buf.writeBoolean(value != null);
        if (value != null) toByteBuf(buf, value);
    }
    default Optional<T> fromByteBufOptional(FriendlyByteBuf buf) { return Optional.ofNullable(fromByteBufNullable(buf)); }
    default void toByteBufOptional(FriendlyByteBuf buf, Optional<T> value) { toByteBufNullable(buf, value.orElse(null)); }
}

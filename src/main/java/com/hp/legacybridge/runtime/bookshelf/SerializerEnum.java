package com.hp.legacybridge.runtime.bookshelf;

import com.google.gson.*;
import java.util.Locale;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;

public class SerializerEnum<T extends Enum<T>> implements ISerializer<T> {
    private final Class<T> type;
    public final T defaultValue;

    public SerializerEnum(Class<T> type) { this(type, null); }
    public SerializerEnum(Class<T> type, T fallback) { this.type = type; this.defaultValue = fallback; }
    private T parse(String name) {
        try { return Enum.valueOf(type, name); }
        catch (IllegalArgumentException absent) {
            try { return Enum.valueOf(type, name.toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException unknown) { return defaultValue; }
        }
    }
    public T fromJSON(JsonElement value) { return parse(value.getAsString()); }
    public JsonElement toJSON(T value) { return new JsonPrimitive(value.name()); }
    public T fromByteBuf(FriendlyByteBuf buf) { return parse(buf.readUtf()); }
    public void toByteBuf(FriendlyByteBuf buf, T value) { buf.writeUtf(value.name()); }
    public Tag toNBT(T value) { return StringTag.valueOf(value.name()); }
    public T fromNBT(Tag tag) {
        if (tag instanceof IntTag index) return type.getEnumConstants()[index.getAsInt()];
        return parse(((StringTag) tag).getAsString());
    }
}

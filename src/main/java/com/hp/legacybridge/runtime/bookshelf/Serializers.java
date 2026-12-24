package com.hp.legacybridge.runtime.bookshelf;

import com.google.gson.*;
import com.hp.legacybridge.runtime.net.Buffers;
import java.util.function.*;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class Serializers {
    private Serializers() {}
    private record Codec<T>(Function<JsonElement,T> parse, Function<T,JsonElement> json,
                            Function<Tag,T> load, Function<T,Tag> save,
                            Function<FriendlyByteBuf,T> read, BiConsumer<FriendlyByteBuf,T> write) implements ISerializer<T> {
        public T fromJSON(JsonElement value) { return parse.apply(value); }
        public JsonElement toJSON(T value) { return json.apply(value); }
        public T fromNBT(Tag tag) { return load.apply(tag); }
        public Tag toNBT(T value) { return save.apply(value); }
        public T fromByteBuf(FriendlyByteBuf buf) { return read.apply(buf); }
        public void toByteBuf(FriendlyByteBuf buf, T value) { write.accept(buf, value); }
    }

    public static final ISerializer<String> STRING = new Codec<String>(JsonElement::getAsString, JsonPrimitive::new,
            tag -> ((StringTag) tag).getAsString(), StringTag::valueOf, FriendlyByteBuf::readUtf, FriendlyByteBuf::writeUtf);
    public static final ISerializer<Integer> INT = new Codec<Integer>(JsonElement::getAsInt, JsonPrimitive::new,
            tag -> ((NumericTag) tag).getAsInt(), IntTag::valueOf, FriendlyByteBuf::readInt, FriendlyByteBuf::writeInt);
    public static final ISerializer<Long> LONG = new Codec<Long>(JsonElement::getAsLong, JsonPrimitive::new,
            tag -> ((NumericTag) tag).getAsLong(), LongTag::valueOf, FriendlyByteBuf::readLong, FriendlyByteBuf::writeLong);
    public static final ISerializer<Float> FLOAT = new Codec<Float>(JsonElement::getAsFloat, JsonPrimitive::new,
            tag -> ((NumericTag) tag).getAsFloat(), FloatTag::valueOf, FriendlyByteBuf::readFloat, FriendlyByteBuf::writeFloat);
    public static final ISerializer<Boolean> BOOLEAN = new Codec<Boolean>(JsonElement::getAsBoolean, JsonPrimitive::new,
            tag -> ((ByteTag) tag).getAsByte() != 0, ByteTag::valueOf, FriendlyByteBuf::readBoolean, FriendlyByteBuf::writeBoolean);
    public static final ISerializer<ResourceLocation> RESOURCE_LOCATION = new Codec<ResourceLocation>(
            json -> ResourceLocation.parse(json.getAsString()), id -> new JsonPrimitive(id.toString()),
            tag -> ResourceLocation.parse(STRING.fromNBT(tag)), id -> STRING.toNBT(id.toString()),
            FriendlyByteBuf::readResourceLocation, FriendlyByteBuf::writeResourceLocation);
    public static final ISerializer<Component> TEXT = new Codec<Component>(
            Serializers::parseText, text -> JsonParser.parseString(textJson(text)),
            tag -> parseText(JsonParser.parseString(STRING.fromNBT(tag))), text -> STRING.toNBT(textJson(text)),
            buf -> parseText(JsonParser.parseString(buf.readUtf())), (buf, text) -> buf.writeUtf(textJson(text)));

    private static String textJson(Component text) { return Component.Serializer.toJson(text, Buffers.access()); }
    private static Component parseText(JsonElement json) {
        Component value = Component.Serializer.fromJson(json, Buffers.access());
        if (value == null) throw new JsonParseException("Missing text");
        return value;
    }
}

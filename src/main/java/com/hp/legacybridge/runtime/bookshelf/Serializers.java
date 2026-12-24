package com.hp.legacybridge.runtime.bookshelf;

import com.google.gson.*;
import com.hp.legacybridge.runtime.LegacyItems;
import com.hp.legacybridge.runtime.Lookups;
import com.hp.legacybridge.runtime.Stacks;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.joml.Vector3f;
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

    public static final ISerializer<BlockPos> BLOCK_POS = new Codec<BlockPos>(
            value -> value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? BlockPos.of(value.getAsLong()) :
                    new BlockPos(axis(value, 0).getAsInt(), axis(value, 1).getAsInt(), axis(value, 2).getAsInt()),
            pos -> xyz(pos.getX(), pos.getY(), pos.getZ()),
            tag -> tag instanceof NumericTag packed ? BlockPos.of(packed.getAsLong()) :
                    new BlockPos(axis(tag, 0).getAsInt(), axis(tag, 1).getAsInt(), axis(tag, 2).getAsInt()),
            pos -> xyz(INT, pos.getX(), pos.getY(), pos.getZ()),
            buf -> BlockPos.of(buf.readLong()), (buf, pos) -> buf.writeLong(pos.asLong()));
    public static final ISerializer<Vector3f> VECTOR_3F = new Codec<Vector3f>(
            value -> new Vector3f(axis(value, 0).getAsFloat(), axis(value, 1).getAsFloat(), axis(value, 2).getAsFloat()),
            vec -> xyz(vec.x(), vec.y(), vec.z()),
            tag -> new Vector3f(axis(tag, 0).getAsFloat(), axis(tag, 1).getAsFloat(), axis(tag, 2).getAsFloat()),
            vec -> xyz(FLOAT, vec.x(), vec.y(), vec.z()),
            buf -> new Vector3f(buf.readFloat(), buf.readFloat(), buf.readFloat()),
            (buf, vec) -> buf.writeFloat(vec.x()).writeFloat(vec.y()).writeFloat(vec.z()));
    public static final ISerializer<Ingredient> INGREDIENT = new Codec<Ingredient>(
            Serializers::ingredient, Serializers::ingredientJson,
            tag -> ingredient(JsonParser.parseString(STRING.fromNBT(tag))),
            value -> STRING.toNBT(ingredientJson(value).toString()),
            buf -> Ingredient.CONTENTS_STREAM_CODEC.decode(Buffers.wrap(buf)),
            (buf, value) -> Ingredient.CONTENTS_STREAM_CODEC.encode(Buffers.wrap(buf), value));
    public static final ISerializer<ItemStack> ITEM_STACK = new Codec<ItemStack>(
            Serializers::stack, Serializers::stackJson,
            tag -> tag instanceof CompoundTag obj ? LegacyItems.of(obj) : stack(new JsonPrimitive(STRING.fromNBT(tag))),
            LegacyItems::serializeNBT, Buffers::readItem, Buffers::writeItem);
    public static final ISerializer<BlockState> BLOCK_STATE = new Codec<BlockState>(
            Serializers::state, Serializers::stateJson,
            tag -> NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), (CompoundTag) tag),
            NbtUtils::writeBlockState, buf -> Block.stateById(buf.readInt()), (buf, state) -> buf.writeInt(Block.getId(state)));
    public static final ISerializer<Sound> SOUND = new Sound.Serializer();

    private static final String[] AXES = {"x", "y", "z"};
    private static JsonElement axis(JsonElement value, int index) {
        if (value instanceof JsonArray array && array.size() == 3) return array.get(index);
        if (value instanceof JsonObject obj && obj.has(AXES[index])) return obj.get(AXES[index]);
        throw new JsonParseException("Expected three coordinates: " + value);
    }
    private static NumericTag axis(Tag tag, int index) {
        if (tag instanceof ListTag list && list.size() == 3) return (NumericTag) list.get(index);
        if (tag instanceof CompoundTag obj && obj.get(AXES[index]) instanceof NumericTag number) return number;
        throw new IllegalArgumentException("Expected three numeric coordinates: " + tag);
    }
    private static JsonObject xyz(Number x, Number y, Number z) {
        var obj = new JsonObject();
        obj.addProperty("x", x);
        obj.addProperty("y", y);
        obj.addProperty("z", z);
        return obj;
    }
    private static <T> CompoundTag xyz(ISerializer<T> type, T x, T y, T z) {
        var tag = new CompoundTag();
        type.toNBT(tag, "x", x);
        type.toNBT(tag, "y", y);
        type.toNBT(tag, "z", z);
        return tag;
    }

    private static Ingredient ingredient(JsonElement value) {
        if (value instanceof JsonArray array && array.isEmpty()) return Ingredient.EMPTY;
        return Ingredient.CODEC.parse(Lookups.provider().createSerializationContext(JsonOps.INSTANCE), value)
                .getOrThrow(JsonParseException::new);
    }
    private static JsonElement ingredientJson(Ingredient value) {
        return Ingredient.CODEC.encodeStart(Lookups.provider().createSerializationContext(JsonOps.INSTANCE), value)
                .getOrThrow(JsonParseException::new);
    }
    private static ItemStack stack(JsonElement value) {
        var obj = value instanceof JsonObject data ? data : new JsonObject();
        var key = value.isJsonPrimitive() ? RESOURCE_LOCATION.fromJSON(value) : RESOURCE_LOCATION.fromJSON(obj, "item");
        if (!BuiltInRegistries.ITEM.containsKey(key)) throw new JsonParseException("Unknown item " + key);
        var item = BuiltInRegistries.ITEM.get(key);
        if (item == Items.AIR) return ItemStack.EMPTY;
        var stack = new ItemStack(item, INT.fromJSON(obj, "count", 1));
        if (obj.has("nbt")) {
            var nbt = obj.get("nbt");
            try { Stacks.setTag(stack, TagParser.parseTag(nbt.isJsonObject() ? nbt.toString() : nbt.getAsString())); }
            catch (CommandSyntaxException ex) { throw new JsonParseException("Invalid NBT for " + key, ex); }
        }
        return stack;
    }
    private static JsonElement stackJson(ItemStack stack) {
        var obj = new JsonObject();
        RESOURCE_LOCATION.toJSON(obj, "item", BuiltInRegistries.ITEM.getKey(stack.getItem()));
        obj.addProperty("count", stack.getCount());
        if (Stacks.hasTag(stack)) obj.addProperty("nbt", Stacks.getTag(stack).toString());
        return obj;
    }

    private static BlockState state(JsonElement data) {
        var id = data instanceof JsonObject obj ? RESOURCE_LOCATION.fromJSON(obj, "block") : RESOURCE_LOCATION.fromJSON(data);
        if (!BuiltInRegistries.BLOCK.containsKey(id)) throw new JsonParseException("Unknown block " + id);
        var block = BuiltInRegistries.BLOCK.get(id);
        var state = block.defaultBlockState();
        if (data instanceof JsonObject obj && obj.has("properties")) {
            for (var entry : obj.getAsJsonObject("properties").entrySet()) {
                var property = block.getStateDefinition().getProperty(entry.getKey());
                if (property == null) throw new JsonParseException("Unknown property " + id + "." + entry.getKey());
                state = set(state, property, entry.getValue().getAsString());
            }
        }
        return state;
    }
    private static <T extends Comparable<T>> BlockState set(BlockState state, Property<T> key, String value) {
        return state.setValue(key, key.getValue(value).orElseThrow(() -> new JsonParseException("Invalid " + key.getName() + ": " + value)));
    }
    private static JsonElement stateJson(BlockState state) {
        var obj = new JsonObject();
        RESOURCE_LOCATION.toJSON(obj, "block", BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        var values = new JsonObject();
        for (var key : state.getProperties()) writeProperty(values, key, state);
        obj.add("properties", values);
        return obj;
    }
    private static <T extends Comparable<T>> void writeProperty(JsonObject obj, Property<T> key, BlockState state) {
        T value = state.getValue(key);
        if (value instanceof Boolean flag) obj.addProperty(key.getName(), flag);
        else if (value instanceof Number number) obj.addProperty(key.getName(), number);
        else obj.addProperty(key.getName(), key.getName(value));
    }

    private static String textJson(Component text) { return Component.Serializer.toJson(text, Buffers.access()); }
    private static Component parseText(JsonElement json) {
        Component value = Component.Serializer.fromJson(json, Buffers.access());
        if (value == null) throw new JsonParseException("Missing text");
        return value;
    }
}

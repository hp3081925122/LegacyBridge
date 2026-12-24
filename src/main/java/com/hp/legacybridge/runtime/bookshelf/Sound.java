package com.hp.legacybridge.runtime.bookshelf;

import com.google.gson.*;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import static com.hp.legacybridge.runtime.bookshelf.Serializers.*;

public final class Sound {
    public final SoundEvent sound;
    public final SoundSource category;
    public final float pitch, volume;

    public Sound(SoundEvent sound, SoundSource category, float pitch, float volume) {
        this.sound = sound;
        this.category = category;
        this.pitch = pitch;
        this.volume = volume;
    }
    public void playSoundAt(Level level, Player player, BlockPos pos) {
        playSoundAt(level, player, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }
    public void playSoundAt(Level level, Player player, double x, double y, double z) {
        level.playSound(player, x, y, z, sound, category, volume, pitch);
    }

    static final class Serializer implements ISerializer<Sound> {
        private final SerializerEnum<SoundSource> source = new SerializerEnum<>(SoundSource.class);
        private Sound read(ResourceLocation key, SoundSource category, float pitch, float volume) {
            if (!(pitch >= 0 && pitch <= 1 && volume >= 0 && volume <= 1))
                throw new JsonParseException("Invalid volume or pitch for " + key);
            var event = BuiltInRegistries.SOUND_EVENT.get(key);
            if (event == null || category == null) throw new JsonParseException("Invalid sound or category: " + key);
            return new Sound(event, category, pitch, volume);
        }
        private ResourceLocation key(Sound value) {
            return Objects.requireNonNull(BuiltInRegistries.SOUND_EVENT.getKey(value.sound));
        }
        public Sound fromJSON(JsonElement data) {
            if (!(data instanceof JsonObject obj)) return read(RESOURCE_LOCATION.fromJSON(data), SoundSource.MASTER, 1, 1);
            return read(RESOURCE_LOCATION.fromJSON(obj, "sound"), source.fromJSON(obj, "category", SoundSource.MASTER),
                    FLOAT.fromJSON(obj, "pitch", 1f), FLOAT.fromJSON(obj, "volume", 1f));
        }
        public JsonElement toJSON(Sound value) {
            var obj = new JsonObject();
            RESOURCE_LOCATION.toJSON(obj, "sound", key(value));
            source.toJSON(obj, "category", value.category);
            FLOAT.toJSON(obj, "pitch", value.pitch);
            FLOAT.toJSON(obj, "volume", value.volume);
            return obj;
        }
        public Tag toNBT(Sound value) {
            var tag = new CompoundTag();
            RESOURCE_LOCATION.toNBT(tag, "sound", key(value));
            source.toNBT(tag, "category", value.category);
            FLOAT.toNBT(tag, "pitch", value.pitch);
            FLOAT.toNBT(tag, "volume", value.volume);
            return tag;
        }
        public Sound fromNBT(Tag data) {
            if (!(data instanceof CompoundTag tag)) return read(RESOURCE_LOCATION.fromNBT(data), SoundSource.MASTER, 1, 1);
            return read(RESOURCE_LOCATION.fromNBT(tag, "sound"), source.fromNBT(tag, "category", SoundSource.MASTER),
                    FLOAT.fromNBT(tag, "pitch", 1f), FLOAT.fromNBT(tag, "volume", 1f));
        }
        public Sound fromByteBuf(FriendlyByteBuf buf) {
            return read(buf.readResourceLocation(), source.fromByteBuf(buf), buf.readFloat(), buf.readFloat());
        }
        public void toByteBuf(FriendlyByteBuf buf, Sound value) {
            buf.writeResourceLocation(key(value));
            source.toByteBuf(buf, value.category);
            buf.writeFloat(value.pitch);
            buf.writeFloat(value.volume);
        }
    }
}

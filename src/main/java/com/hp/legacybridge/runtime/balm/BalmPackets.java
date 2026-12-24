package com.hp.legacybridge.runtime.balm;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;
import net.blay09.mods.balm.api.config.BalmConfigData;
import net.blay09.mods.balm.api.network.BalmNetworking;
import net.blay09.mods.balm.api.network.SyncConfigMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** 旧消息保留原有编码和处理器，外层类型由注册时的资源名确定。 */
public final class BalmPackets {
    private BalmPackets() {}
    private record Wrapped(Type<Wrapped> type, Object message) implements CustomPacketPayload {}
    private static final ConcurrentHashMap<Class<?>,CustomPacketPayload.Type<Wrapped>> TYPES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>,CustomPacketPayload.Type<?>> CONFIGS = new ConcurrentHashMap<>();

    private static CustomPacketPayload.Type<Wrapped> bind(ResourceLocation id, Class<?> message) {
        var type = new CustomPacketPayload.Type<Wrapped>(id);
        var old = TYPES.putIfAbsent(message, type);
        if (old != null && !old.equals(type))
            throw new IllegalArgumentException("Conflicting Balm packet ids for " + message.getName() + ": " + old.id() + " and " + id);
        return old == null ? type : old;
    }

    public static CustomPacketPayload payload(Object message) {
        if (message instanceof CustomPacketPayload nativeMessage) return nativeMessage;
        var type = TYPES.get(message.getClass());
        if (type == null) throw new IllegalArgumentException("Unregistered Balm packet " + message.getClass().getName());
        return new Wrapped(type, message);
    }

    public static <T> void registerClientboundPacket(BalmNetworking network, ResourceLocation id, Class<T> message,
            BiConsumer<T,FriendlyByteBuf> encoder, Function<FriendlyByteBuf,T> decoder, BiConsumer<Player,T> handler) {
        var type = bind(id, message);
        network.registerClientboundPacket(type, Wrapped.class,
                (buf, packet) -> encoder.accept(message.cast(packet.message()), buf),
                buf -> new Wrapped(type, decoder.apply(buf)),
                (player, packet) -> handler.accept(player, message.cast(packet.message())));
    }

    public static <T> void registerServerboundPacket(BalmNetworking network, ResourceLocation id, Class<T> message,
            BiConsumer<T,FriendlyByteBuf> encoder, Function<FriendlyByteBuf,T> decoder, BiConsumer<ServerPlayer,T> handler) {
        var type = bind(id, message);
        network.registerServerboundPacket(type, Wrapped.class,
                (buf, packet) -> encoder.accept(message.cast(packet.message()), buf),
                buf -> new Wrapped(type, decoder.apply(buf)),
                (player, packet) -> handler.accept(player, message.cast(packet.message())));
    }

    public static <D extends BalmConfigData,M extends SyncConfigMessage<D>> void register(
            ResourceLocation id, Class<M> message, Function<D,M> factory, Class<D> data, Supplier<D> defaults) {
        var type = new CustomPacketPayload.Type<M>(id);
        var old = CONFIGS.putIfAbsent(message, type);
        if (old != null && !old.equals(type)) throw new IllegalArgumentException("Conflicting Balm config ids for " + message.getName());
        SyncConfigMessage.register(type, message, factory, data, defaults);
    }

    public static CustomPacketPayload.Type<?> configType(Class<?> message) {
        var type = CONFIGS.get(message);
        if (type == null) throw new IllegalStateException("Unregistered Balm config " + message.getName());
        return type;
    }
}

package com.hp.legacybridge.runtime.puzzles;

import fuzs.puzzleslib.api.network.v2.MessageV2;
import fuzs.puzzleslib.api.network.v3.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

/** 两代消息共用新版网络注册器。消息方向、处理线程和编解码交给前置的旧消息接口。 */
public interface PuzzlesNetwork {
    enum Direction { TO_CLIENT, TO_SERVER }
    NetworkHandler.Builder network();
    static PuzzlesNetwork build(String modId) {
        var network = NetworkHandler.builder(modId);
        return () -> network;
    }

    default <T extends MessageV2<T>> void register(Class<T> type, Supplier<T> factory, Direction side) {
        switch (side) {
            case TO_CLIENT -> network().registerLegacyClientbound(type, factory);
            case TO_SERVER -> network().registerLegacyServerbound(type, factory);
        }
    }
    default void sendTo(MessageV2<?> message, ServerPlayer player) {
        network().sendTo(player, message.toClientboundMessage());
    }
    default void sendToServer(MessageV2<?> message) {
        network().sendToServer(message.toServerboundMessage());
    }
    default void sendToAllNear(MessageV2<?> message, BlockPos pos, Level level) {
        network().sendToAllNear(null, pos.getX(), pos.getY(), pos.getZ(), 64.0, (ServerLevel) level, message.toClientboundMessage());
    }

    default void sendToAll(MessageV2<?> message) { sendToAllExcept(message, null); }
    default void sendToAllExcept(MessageV2<?> message, ServerPlayer except) {
        network().sendToAll(fuzs.puzzleslib.api.core.v1.CommonAbstractions.INSTANCE.getMinecraftServer(), except, message.toClientboundMessage());
    }
    default void sendToAllNear(MessageV2<?> message, double x, double y, double z, double radius, Level level) {
        sendToAllNearExcept(message, null, x, y, z, radius, level);
    }
    default void sendToAllNearExcept(MessageV2<?> message, ServerPlayer except, double x, double y, double z, double radius, Level level) {
        network().sendToAllNear(except, x, y, z, radius, (ServerLevel) level, message.toClientboundMessage());
    }
    default void sendToAllTracking(MessageV2<?> message, Entity entity) {
        network().sendToAllTracking(entity, message.toClientboundMessage(), false);
    }
    default void sendToAllTrackingAndSelf(MessageV2<?> message, Entity entity) {
        network().sendToAllTracking(entity, message.toClientboundMessage(), true);
    }
    default void sendToDimension(MessageV2<?> message, Level level) {
        network().sendToAll((ServerLevel) level, message.toClientboundMessage());
    }
    default void sendToDimension(MessageV2<?> message, net.minecraft.resources.ResourceKey<Level> dimension) {
        var server = fuzs.puzzleslib.api.core.v1.CommonAbstractions.INSTANCE.getMinecraftServer();
        var level = server.getLevel(dimension);
        if (level != null) sendToDimension(message, level);
    }
    default net.minecraft.network.protocol.Packet<?> toClientboundPacket(MessageV2<?> message) {
        return network().toClientboundPacket(message.toClientboundMessage());
    }
    default net.minecraft.network.protocol.Packet<?> toServerboundPacket(MessageV2<?> message) {
        return network().toServerboundPacket(message.toServerboundMessage());
    }

    static void sendToAllTracking(NetworkHandler network, Entity entity, Record message) {
        network.sendToAllTracking(entity, (ClientboundMessage<?>) message, false);
    }
}

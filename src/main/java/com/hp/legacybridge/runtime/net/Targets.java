package com.hp.legacybridge.runtime.net;

import java.util.*;
import java.util.function.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class Targets<T> {
    public static final Targets<ServerPlayer> PLAYER = new Targets<>((player, packet) -> player.connection.send(packet));
    public static final Targets<ResourceKey<Level>> DIMENSION = new Targets<>((dimension, packet) -> players().broadcastAll(packet, dimension));
    public static final Targets<TargetPoint> NEAR = new Targets<>((p, packet) ->
            players().broadcast(p.excluded, p.x, p.y, p.z, p.radius, p.dimension, packet));
    public static final Targets<Void> ALL = new Targets<>((v, packet) -> players().broadcastAll(packet));
    public static final Targets<Void> SERVER = new Targets<>(Direction.PLAY_TO_SERVER, (v, packet) -> ClientSend.send(packet));
    public static final Targets<Entity> TRACKING_ENTITY = new Targets<>((entity, packet) -> level(entity).getChunkSource().broadcast(entity, packet));
    public static final Targets<Entity> TRACKING_ENTITY_AND_SELF = new Targets<>((entity, packet) -> level(entity).getChunkSource().broadcastAndSend(entity, packet));
    public static final Targets<LevelChunk> TRACKING_CHUNK = new Targets<>((chunk, packet) -> {
        if (!(chunk.getLevel() instanceof ServerLevel level)) throw new IllegalStateException("Expected a server chunk");
        for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayers(chunk.getPos(), false)) player.connection.send(packet);
    });
    public static final Targets<List<Connection>> NMLIST = new Targets<>((connections, packet) -> {
        for (var connection : connections) connection.send(packet);
    });
    private final BiConsumer<T, Packet<?>> dispatch;
    private final Direction direction;
    private Targets(BiConsumer<T, Packet<?>> dispatch) { this(Direction.PLAY_TO_CLIENT, dispatch); }
    private Targets(Direction direction, BiConsumer<T, Packet<?>> dispatch) {
        this.direction = direction; this.dispatch = dispatch;
    }
    private static PlayerList players() {
        return Objects.requireNonNull(ServerLifecycleHooks.getCurrentServer(), "Missing active server").getPlayerList();
    }
    private static ServerLevel level(Entity entity) {
        if (entity.level() instanceof ServerLevel level) return level;
        throw new IllegalStateException("Expected a server entity");
    }
    public PacketTarget with(Supplier<T> src) { return new PacketTarget(direction, packet -> dispatch.accept(src.get(), packet)); }
    public PacketTarget noArg() { return with(() -> null); }
    public record TargetPoint(ServerPlayer excluded, double x, double y, double z, double radius, ResourceKey<Level> dimension) {
        public TargetPoint(double x, double y, double z, double radius, ResourceKey<Level> dimension) {
            this(null,x,y,z,radius,dimension);
        }
        public static Supplier<TargetPoint> p(double x, double y, double z, double radius, ResourceKey<Level> dimension) {
            return () -> new TargetPoint(x,y,z,radius,dimension);
        }
    }
    public record PacketTarget(Direction direction, Consumer<Packet<?>> sink) {
        public void send(Packet<?> packet) { sink.accept(packet); }
        public Direction getDirection() { return direction; }
        void deliver(Channels.Envelope envelope) {
            if (direction == Direction.PLAY_TO_CLIENT) send(new ClientboundCustomPayloadPacket(envelope));
            else send(new ServerboundCustomPayloadPacket(envelope));
        }
    }
    private static final class ClientSend {
        static void send(Packet<?> value) {
            Objects.requireNonNull(net.minecraft.client.Minecraft.getInstance().getConnection(), "Not connected").send(value);
        }
    }
}
package com.hp.legacybridge.runtime.net;

import com.google.common.collect.MapMaker;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.ConfigurationTask;
import net.neoforged.neoforge.network.configuration.ICustomConfigurationTask;
import net.neoforged.neoforge.network.event.*;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.HandlerThread;
import org.slf4j.LoggerFactory;

/** 在双方的配置阶段交换原通道版本。游戏阶段使用分方向的载荷，解码前检查消息编号及允许的方向。 */
public final class Channels {
    private static final Map<ResourceLocation,Channel> LOCAL = new ConcurrentHashMap<>();
    private static final Map<Connection,Map<ResourceLocation,String>> REMOTE = new MapMaker().weakKeys().makeMap();
    private static final Map<Connection,Boolean> PENDING = new MapMaker().weakKeys().makeMap();
    private static final ConfigurationTask.Type HANDSHAKE = new ConfigurationTask.Type("legacybridge:channels");
    private static final int MAX_CHANNELS = 1024;
    public record ChannelData(ResourceLocation res, String version, boolean required) {}
    public static final ChannelData ABSENT = new ChannelData(ResourceLocation.withDefaultNamespace("absent"), "ABSENT \ud83e\udd14", false);
    public static final String ACCEPTVANILLA = "ALLOWVANILLA \ud83d\udc93\ud83d\udc93\ud83d\udc93";
    private Channels() {}
    public static Predicate<String> acceptMissingOr(String version) { return acceptMissingOr(version::equals); }
    public static Predicate<String> acceptMissingOr(Predicate<String> predicate) {
        return value -> value.equals(ABSENT.version) || value.equals(ACCEPTVANILLA) || predicate.test(value);
    }
    public static Channel newSimpleChannel(ResourceLocation name, Supplier<String> version,
                                           Predicate<String> client, Predicate<String> server) {
        var entry = new Channel(name, version.get(), client, server);
        if (LOCAL.putIfAbsent(name, entry) != null) throw new IllegalArgumentException("Duplicate channel " + name);
        return entry;
    }
    public static final class ChannelBuilder {
        private ResourceLocation id;
        private Supplier<String> version;
        private Predicate<String> client;
        private Predicate<String> server;
        public static ChannelBuilder named(ResourceLocation id) {
            var instance = new ChannelBuilder();
            instance.id = id;
            return instance;
        }
        public ChannelBuilder networkProtocolVersion(Supplier<String> value) { version = value; return this; }
        public ChannelBuilder clientAcceptedVersions(Predicate<String> value) { client = value; return this; }
        public ChannelBuilder serverAcceptedVersions(Predicate<String> value) { server = value; return this; }
        public Channel simpleChannel() { return newSimpleChannel(id, version, client, server); }
    }
    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1").optional();
        registrar.configurationBidirectional(Hello.ID, Hello.CODEC, Channels::handshake);
        var network = registrar.executesOn(HandlerThread.NETWORK);
        network.playToClient(Envelope.TO_CLIENT, Envelope.codec(Direction.PLAY_TO_CLIENT), Channels::receive);
        network.playToServer(Envelope.TO_SERVER, Envelope.codec(Direction.PLAY_TO_SERVER), Channels::receive);
    }
    public static void configure(RegisterConfigurationTasksEvent event) {
        var listener = event.getListener();
        Connection connection = listener.getConnection();
        REMOTE.remove(connection);
        if (connection.isMemoryConnection()) {
            REMOTE.put(connection, versions());
            return;
        }
        if (!listener.hasChannel(Hello.ID.id())) {
            var missing = mismatch(Map.of(), true);
            if (missing != null) listener.disconnect(missing);
            return;
        }
        event.register(new ICustomConfigurationTask() {
            @Override public ConfigurationTask.Type type() { return HANDSHAKE; }
            @Override public void run(Consumer<CustomPacketPayload> send) {
                PENDING.put(connection, Boolean.TRUE);
                send.accept(new Hello(versions()));
            }
        });
    }
    private static Map<ResourceLocation,String> versions() {
        Map<ResourceLocation,String> result = new TreeMap<>();
        LOCAL.forEach((name, channel) -> result.put(name, channel.version));
        return Map.copyOf(result);
    }
    private static Component mismatch(Map<ResourceLocation,String> remote, boolean server) {
        for (var channel : LOCAL.values()) {
            String version = remote.getOrDefault(channel.name, ABSENT.version());
            if (!(server ? channel.acceptsClient : channel.acceptsServer).test(version))
                return Component.literal("LegacyBridge: incompatible channel " + channel.name + " (local " + channel.version + ", remote " + version + ")");
        }
        return null;
    }
    private static void handshake(Hello packet, IPayloadContext ctx) {
        boolean server = ctx.flow() == PacketFlow.SERVERBOUND;
        if (server && PENDING.remove(ctx.connection()) == null) {
            ctx.disconnect(Component.literal("LegacyBridge: unexpected channel negotiation"));
            return;
        }
        var problem = mismatch(packet.channels, server);
        if (problem != null) { ctx.disconnect(problem); return; }
        REMOTE.put(ctx.connection(), packet.channels);
        LoggerFactory.getLogger("LegacyBridge").debug("Legacy channel negotiation accepted {} channels ({})", packet.channels.size(), ctx.flow());
        if (server) ctx.finishCurrentTask(HANDSHAKE);
        else ctx.reply(new Hello(versions()));
    }
    static boolean present(Connection connection, ResourceLocation name) {
        return connection.isMemoryConnection() ? LOCAL.containsKey(name) : REMOTE.getOrDefault(connection, Map.of()).containsKey(name);
    }
    private static void receive(Envelope packet, IPayloadContext ctx) {
        var expected = ctx.flow() == PacketFlow.SERVERBOUND ? Direction.PLAY_TO_SERVER : Direction.PLAY_TO_CLIENT;
        if (expected != packet.direction || !present(ctx.connection(), packet.channel.name)) {
            ctx.disconnect(Component.literal("LegacyBridge: unnegotiated channel " + packet.channel.name));
            return;
        }
        var old = new LegacyEvent.Context(expected, ctx);
        // 首个游戏包可能早于客户端世界创建，解码必须沿用传输包本身的注册表。
        var buf = new RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(packet.message), packet.access, packet.connectionType);
        try {
            var value = packet.handler.decoder().apply(buf);
            packet.handler.handle(value, old);
        } finally { buf.release(); }
        if (!old.getPacketHandled()) LoggerFactory.getLogger("LegacyBridge").debug("Legacy handler {} did not mark message {} handled",
                packet.channel.name, packet.handler.id());
    }
    private record Hello(Map<ResourceLocation,String> channels) implements CustomPacketPayload {
        static final Type<Hello> ID = new Type<>(ResourceLocation.fromNamespaceAndPath("legacybridge", "channel_list"));
        static final StreamCodec<FriendlyByteBuf,Hello> CODEC = StreamCodec.of((out, hello) -> {
            if (hello.channels.size() > MAX_CHANNELS) throw new IllegalArgumentException("Channel list too large");
            out.writeVarInt(hello.channels.size());
            hello.channels.forEach((key, value) -> { out.writeResourceLocation(key); out.writeUtf(value, 256); });
        }, in -> {
            int size = in.readVarInt();
            if (size < 0 || size > MAX_CHANNELS) throw new IllegalArgumentException("Invalid channel count");
            var channels = new HashMap<ResourceLocation,String>();
            for (int i = 0; i < size; i++) if (channels.put(in.readResourceLocation(), in.readUtf(256)) != null)
                throw new IllegalArgumentException("Duplicate channel in handshake");
            return new Hello(Map.copyOf(channels));
        });
        @Override public Type<Hello> type() { return ID; }
    }
    static int limit(Direction dir) { return dir == Direction.PLAY_TO_SERVER ? 32767 : 1048576; }
    record Envelope(Channel channel, Indexed.MessageHandler<?> handler, Direction direction, byte[] message,
                    net.minecraft.core.RegistryAccess access,
                    net.neoforged.neoforge.network.connection.ConnectionType connectionType) implements CustomPacketPayload {
        static final Type<Envelope> TO_CLIENT = new Type<>(ResourceLocation.fromNamespaceAndPath("legacybridge","play_client"));
        static final Type<Envelope> TO_SERVER = new Type<>(ResourceLocation.fromNamespaceAndPath("legacybridge","play_server"));
        @Override public Type<Envelope> type() { return direction == Direction.PLAY_TO_SERVER ? TO_SERVER : TO_CLIENT; }
        static StreamCodec<RegistryFriendlyByteBuf, Envelope> codec(Direction dir) {
            return StreamCodec.of((out, value) -> {
                if (value.direction != dir) throw new IllegalArgumentException("Misdirected legacy payload");
                value.handler.check(dir);
                out.writeResourceLocation(value.channel.name);
                out.writeByte(value.handler.id());
                out.writeByteArray(value.message);
            }, in -> {
                var id = in.readResourceLocation();
                Channel channel = LOCAL.get(id);
                if (channel == null) throw new IllegalArgumentException("Unknown legacy channel " + id);
                var handler = channel.inbound(in.readUnsignedByte(), dir);
                return new Envelope(channel, handler, dir, in.readByteArray(limit(dir)), in.registryAccess(), in.getConnectionType());
            });
        }
    }
}
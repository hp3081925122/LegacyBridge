package com.hp.legacybridge.runtime.net;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.*;
import net.minecraft.resources.ResourceLocation;
import com.hp.legacybridge.runtime.net.Indexed.MessageHandler;

public final class Channel {
    final ResourceLocation name;
    final String version;
    final Predicate<String> acceptsServer;
    final Predicate<String> acceptsClient;
    private final Map<Class<?>,MessageHandler<?>> classes = new ConcurrentHashMap<>();
    private final Map<Integer,MessageHandler<?>> handlers = new ConcurrentHashMap<>();
    Channel(ResourceLocation name, String version, Predicate<String> client, Predicate<String> server) {
        this.name = Objects.requireNonNull(name);
        this.version = Objects.requireNonNull(version);
        acceptsServer = Objects.requireNonNull(client);
        acceptsClient = Objects.requireNonNull(server);
    }
    public <M> MessageHandler<M> registerMessage(int id, Class<M> type, BiConsumer<M,FriendlyByteBuf> writer,
            Function<FriendlyByteBuf,M> reader, BiConsumer<M,Supplier<LegacyEvent.Context>> consumer) {
        return registerMessage(id, type, writer, reader, consumer, Optional.empty());
    }
    public synchronized <M> MessageHandler<M> registerMessage(int id, Class<M> type, BiConsumer<M,FriendlyByteBuf> writer,
            Function<FriendlyByteBuf,M> reader, BiConsumer<M,Supplier<LegacyEvent.Context>> consumer, Optional<Direction> direction) {
        if (id < 0 || id > 255 || classes.containsKey(type) || handlers.containsKey(id))
            throw new IllegalArgumentException("Invalid or duplicate message " + name + "/" + id + " " + type);
        if (direction.isPresent() && direction.get() != Direction.PLAY_TO_CLIENT && direction.get() != Direction.PLAY_TO_SERVER)
            throw new IllegalArgumentException("Login packet needs a configuration adapter " + name + "/" + id);
        // 单向通道的发送端可以只注册写入器，接收端可以省略写入器。
        if (writer == null && (reader == null || consumer == null))
            throw new IllegalArgumentException("No usable message direction " + name + "/" + id);
        var handler = new MessageHandler<>(id,type,writer,reader,consumer,direction.orElse(null));
        classes.put(type, handler);
        handlers.put(id, handler);
        return handler;
    }
    MessageHandler<?> inbound(int id, Direction direction) {
        var handler = handlers.get(id);
        if (handler == null) throw new IllegalArgumentException("Unknown message " + name + "/" + id);
        handler.check(direction);
        if (handler.decoder() == null || handler.consumer() == null)
            throw new IllegalArgumentException("Message is send-only on this side " + name + "/" + id);
        return handler;
    }
    private MessageHandler<?> outbound(Object message) {
        var handler = classes.get(message.getClass());
        if (handler == null) throw new IllegalArgumentException("Unregistered message " + name + " " + message.getClass());
        return handler;
    }
    public <M> int encodeMessage(M message, FriendlyByteBuf output) {
        var handler = outbound(message);
        output.writeByte(handler.id());
        handler.write(message, output);
        return Integer.MIN_VALUE;
    }
    Channels.Envelope packet(Object message, Direction direction) {
        var handler = outbound(message);
        handler.check(direction);
        var buf = Buffers.wrap(io.netty.buffer.Unpooled.buffer());
        try {
            handler.write(message, buf);
            if (buf.readableBytes() > Channels.limit(direction)) throw new IllegalArgumentException("Oversized message " + name);
            byte[] snapshot = new byte[buf.readableBytes()];
            buf.readBytes(snapshot);
            return new Channels.Envelope(this, handler, direction, snapshot, buf.registryAccess(), buf.getConnectionType());
        } finally { buf.release(); }
    }
    public <M> void sendToServer(M message) {
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(packet(message, Direction.PLAY_TO_SERVER));
    }
    public <M> void sendTo(M message, Connection connection, Direction direction) {
        connection.send(toVanillaPacket(message, direction));
    }
    public <M> Packet<?> toVanillaPacket(M message, Direction direction) {
        return switch (direction) {
            case PLAY_TO_CLIENT -> new ClientboundCustomPayloadPacket(packet(message, direction));
            case PLAY_TO_SERVER -> new ServerboundCustomPayloadPacket(packet(message, direction));
            default -> throw new IllegalArgumentException("Expected a play packet");
        };
    }
    public <M> void send(Targets.PacketTarget target, M message) { target.deliver(packet(message, target.getDirection())); }
    public <M> void reply(M message, LegacyEvent.Context ctx) { ctx.delegate.reply(packet(message, ctx.getDirection().reply())); }
    public boolean isRemotePresent(Connection connection) { return Channels.present(connection, name); }
    public <M> MessageBuilder<M> messageBuilder(Class<M> type, int id) { return new MessageBuilder<>(this, id, type, null); }
    public <M> MessageBuilder<M> messageBuilder(Class<M> type, int id, Direction dir) { return new MessageBuilder<>(this, id, type, dir); }

    public static final class MessageBuilder<M> {
        private final Channel channel;
        private final int id;
        private final Class<M> type;
        private final Direction direction;
        private BiConsumer<M,FriendlyByteBuf> encoder;
        private Function<FriendlyByteBuf,M> decoder;
        private BiConsumer<M,Supplier<LegacyEvent.Context>> consumer;
        MessageBuilder(Channel channel, int id, Class<M> type, Direction dir) {
            this.channel = channel; this.id = id; this.type = type; direction = dir;
        }
        public MessageBuilder<M> encoder(BiConsumer<M,FriendlyByteBuf> value) { encoder = value; return this; }
        public MessageBuilder<M> decoder(Function<FriendlyByteBuf,M> value) { decoder = value; return this; }
        public MessageBuilder<M> consumerNetworkThread(BiConsumer<M,Supplier<LegacyEvent.Context>> value) { consumer = value; return this; }
        public interface ToBooleanBiFunction<T,U> { boolean applyAsBool(T t, U u); }
        public MessageBuilder<M> consumerNetworkThread(ToBooleanBiFunction<M,Supplier<LegacyEvent.Context>> value) {
            consumer = (message, context) -> context.get().setPacketHandled(value.applyAsBool(message, context));
            return this;
        }
        public MessageBuilder<M> consumerMainThread(BiConsumer<M,Supplier<LegacyEvent.Context>> value) {
            consumer = (message, context) -> {
                var ctx = context.get();
                ctx.enqueueWork(() -> value.accept(message, context));
                ctx.setPacketHandled(true);
            };
            return this;
        }
        public void add() { channel.registerMessage(id, type, encoder, decoder, consumer, Optional.ofNullable(direction)); }
    }
}
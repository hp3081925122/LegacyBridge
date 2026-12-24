package com.hp.legacybridge.runtime.net;

import io.netty.util.Attribute;
import io.netty.util.AttributeKey;
import java.util.concurrent.CompletableFuture;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public final class LegacyEvent {
    private LegacyEvent() {}
    public static final class Context {
        private final Direction direction;
        final IPayloadContext delegate;
        private volatile boolean handled;
        Context(Direction direction, IPayloadContext delegate) {
            this.direction = direction; this.delegate = delegate;
        }
        public Direction getDirection() { return direction; }
        public void setPacketHandled(boolean handled) { this.handled = handled; }
        public boolean getPacketHandled() { return handled; }
        public CompletableFuture<Void> enqueueWork(Runnable action) { return delegate.enqueueWork(action); }
        public ServerPlayer getSender() {
            return direction == Direction.PLAY_TO_SERVER && delegate.player() instanceof ServerPlayer player ? player : null;
        }
        public Connection getNetworkManager() { return delegate.connection(); }
        public <T> Attribute<T> attr(AttributeKey<T> key) { return getNetworkManager().channel().attr(key); }
    }
}
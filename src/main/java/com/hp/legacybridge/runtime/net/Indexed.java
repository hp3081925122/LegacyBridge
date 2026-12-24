package com.hp.legacybridge.runtime.net;

import java.util.function.*;
import net.minecraft.network.FriendlyByteBuf;

public final class Indexed {
    private Indexed() {}
    public record MessageHandler<M>(int id, Class<M> type, BiConsumer<M, FriendlyByteBuf> encoder,
            Function<FriendlyByteBuf, M> decoder, BiConsumer<M, Supplier<LegacyEvent.Context>> consumer,
            Direction direction) {
        void check(Direction incoming) {
            if (direction != null && direction != incoming)
                throw new IllegalArgumentException("Unexpected direction for " + type.getName() + ": " + incoming);
        }
        void write(Object value, FriendlyByteBuf out) {
            if (encoder == null) throw new IllegalStateException("Message is receive-only on this side " + type.getName());
            encoder.accept(type.cast(value),out);
        }
        void handle(Object value, LegacyEvent.Context context) {
            check(context.getDirection());
            consumer.accept(type.cast(value), () -> context);
        }
    }
}
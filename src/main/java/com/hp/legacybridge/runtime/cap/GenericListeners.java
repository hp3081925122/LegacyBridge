package com.hp.legacybridge.runtime.cap;

import java.util.function.Consumer;
import net.jodah.typetools.TypeResolver;
import net.neoforged.bus.api.*;

public final class GenericListeners {
    private GenericListeners() {}
    public static void addGenericListener(IEventBus bus, Class<?> parameter, Consumer<?> consumer) {
        addGenericListener(bus,parameter,EventPriority.NORMAL,false,consumer);
    }
    public static void addGenericListener(IEventBus bus, Class<?> parameter, EventPriority priority, Consumer<?> consumer) {
        addGenericListener(bus,parameter,priority,false,consumer);
    }
    public static void addGenericListener(IEventBus bus, Class<?> parameter, EventPriority priority, boolean canceled, Consumer<?> consumer) {
        var event = TypeResolver.resolveRawArgument(Consumer.class,consumer.getClass());
        if (event == null || !GenericEvent.class.isAssignableFrom(event))
            throw new IllegalArgumentException("Cannot resolve generic event type for " + consumer.getClass());
        addGenericListener(bus,parameter,priority,canceled,event,consumer);
    }
    @SuppressWarnings({"unchecked","rawtypes"})
    public static void addGenericListener(IEventBus bus, Class<?> parameter, EventPriority priority, boolean canceled, Class<?> event, Consumer<?> consumer) {
        var listener = (Consumer)consumer;
        bus.addListener(priority,canceled,event.asSubclass(Event.class),value -> {
            if (value instanceof IGenericEvent<?> generic && generic.getGenericType() == parameter) listener.accept(value);
        });
    }
}
package com.hp.legacybridge.runtime.cap;

import net.neoforged.bus.api.Event;

public class GenericEvent<T> extends Event implements IGenericEvent<T> {
    private final Class<T> type;
    public GenericEvent() { this(null); }
    protected GenericEvent(Class<T> type) { this.type = type; }
    @Override public java.lang.reflect.Type getGenericType() { return type; }
}
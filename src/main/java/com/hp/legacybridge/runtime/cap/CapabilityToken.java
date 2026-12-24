package com.hp.legacybridge.runtime.cap;

import java.lang.reflect.*;

public abstract class CapabilityToken<T> {
    private final Class<?> raw;
    protected CapabilityToken() {
        Type type = getClass().getGenericSuperclass();
        if (!(type instanceof ParameterizedType typed)) throw new IllegalStateException("A capability token requires a concrete type");
        Type supplied = typed.getActualTypeArguments()[0];
        if (supplied instanceof ParameterizedType param) supplied = param.getRawType();
        if (!(supplied instanceof Class<?> actual)) throw new IllegalArgumentException("Invalid capability token type: " + supplied);
        this.raw = actual;
    }
    final Class<?> raw() { return raw; }
    protected final String getType() { return CapabilityManager.name(raw); }
    @Override public String toString() { return "CapabilityToken[" + getType() + "]"; }
}
package com.hp.legacybridge.runtime.cap;

import java.util.*;
import java.util.function.Consumer;

public final class Capability<T> {
    private final String name;
    private volatile boolean ready;
    private volatile java.util.function.Function<Object,T> fallback;

    /** 已由原生附件持有的组件只绑定查询入口，避免再次创建和保存。 */
    public synchronized void bindFallback(java.util.function.Function<Object,T> reader) {
        if (fallback != null) throw new IllegalStateException("Duplicate capability adapter " + name);
        fallback = Objects.requireNonNull(reader);
    }
    T fallback(Object owner) {
        var reader = fallback;
        return reader == null ? null : reader.apply(owner);
    }
    private List<Consumer<Capability<T>>> pending;
    Capability(String name) { this.name = name; }
    public String getName() { return name; }
    public boolean isRegistered() { return ready; }
    public <R> LazyOptional<R> orEmpty(Capability<R> request, LazyOptional<T> offered) {
        return request == this ? offered.cast() : LazyOptional.empty();
    }
    public Capability<T> addListener(Consumer<Capability<T>> task) {
        synchronized (this) {
            if (!ready) {
                if (pending == null) pending = new ArrayList<>();
                pending.add(Objects.requireNonNull(task));
                return this;
            }
        }
        task.accept(this);
        return this;
    }
    void registered() {
        List<Consumer<Capability<T>>> callbacks;
        synchronized (this) {
            if (ready) return;
            ready = true;
            callbacks = pending;
            pending = null;
        }
        if (callbacks != null) callbacks.forEach(f -> f.accept(this));
    }
    @Override public String toString() { return "Capability[" + name + "]"; }
}
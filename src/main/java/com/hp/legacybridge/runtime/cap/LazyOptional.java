package com.hp.legacybridge.runtime.cap;

import java.util.*;

/** 求值、注册监听与失效由同一把锁串行化。用户回调在释放锁后执行，避免监听器重入时修改遍历集合。 */
public final class LazyOptional<T> {
    private static final LazyOptional<?> EMPTY = new LazyOptional<>(null);
    private final NonNullSupplier<T> source;
    private volatile boolean active;
    private volatile boolean computed;
    private T result;
    private Set<NonNullConsumer<LazyOptional<T>>> listeners;

    private LazyOptional(NonNullSupplier<T> source) { this.source = source; active = source != null; }
    public static <T> LazyOptional<T> of(NonNullSupplier<T> source) {
        return source == null ? empty() : new LazyOptional<>(source);
    }
    public static <T> LazyOptional<T> empty() { return EMPTY.cast(); }
    @SuppressWarnings("unchecked")
    public <U> LazyOptional<U> cast() { return (LazyOptional<U>)this; }
    private T value() {
        if (!active) return null;
        if (!computed) synchronized (this) {
            if (active && !computed) {
                result = source.get();
                if (result == null) org.slf4j.LoggerFactory.getLogger("LegacyBridge").warn("Capability provider returned null: {}",source.getClass());
                computed = true;
            }
        }
        return active ? result : null;
    }
    private T required() {
        var value = value();
        if (value == null) throw new IllegalStateException("An invalid or empty capability was resolved");
        return value;
    }
    public boolean isPresent() { return active; }
    public void ifPresent(NonNullConsumer<? super T> consumer) {
        var current = value();
        if (current != null) consumer.accept(current);
    }
    public <U> LazyOptional<U> lazyMap(NonNullFunction<? super T, ? extends U> mapper) {
        Objects.requireNonNull(mapper);
        return active ? of(() -> mapper.apply(required())) : empty();
    }
    public <U> Optional<U> map(NonNullFunction<? super T, ? extends U> mapper) {
        Objects.requireNonNull(mapper);
        return active ? Optional.of(mapper.apply(required())) : Optional.empty();
    }
    public Optional<T> filter(NonNullPredicate<? super T> check) {
        Objects.requireNonNull(check);
        return resolve().filter(check::test);
    }
    public Optional<T> resolve() { return Optional.ofNullable(value()); }
    public T orElse(T fallback) { var current = value(); return current == null ? fallback : current; }
    public T orElseGet(NonNullSupplier<? extends T> fallback) { var current = value(); return current == null ? fallback.get() : current; }
    public <E extends Throwable> T orElseThrow(NonNullSupplier<? extends E> error) throws E {
        T current = value();
        if (current == null) throw error.get();
        return current;
    }
    public void addListener(NonNullConsumer<LazyOptional<T>> listener) {
        Objects.requireNonNull(listener);
        synchronized (this) {
            if (active) {
                if (listeners == null) listeners = new LinkedHashSet<>();
                listeners.add(listener);
                return;
            }
        }
        listener.accept(this);
    }
    public synchronized void removeListener(NonNullConsumer<LazyOptional<T>> listener) {
        if (listeners != null) listeners.remove(listener);
    }
    public void invalidate() {
        Set<NonNullConsumer<LazyOptional<T>>> pending;
        synchronized (this) {
            if (!active) return;
            active = false;
            pending = listeners;
            listeners = null;
        }
        if (pending != null) for (var listener : pending) listener.accept(this);
    }
}
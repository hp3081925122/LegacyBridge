package com.hp.legacybridge.runtime;

import java.util.function.Supplier;

/** 旧接口允许把空值作为一次成功的计算结果，并且可以由第三方自行实现。 */
@FunctionalInterface
public interface LegacyLazy<T> extends Supplier<T> {
    static <T> LegacyLazy<T> of(Supplier<T> supplier) {
        return new Cell<>(supplier);
    }
    static <T> LegacyLazy<T> concurrentOf(Supplier<T> supplier) {
        return new Cell<>(supplier) {
            @Override public synchronized T get() { return super.get(); }
        };
    }
    class Cell<T> implements LegacyLazy<T> {
        private Supplier<T> loader;
        private T cached;
        private Cell(Supplier<T> loader) { this.loader = loader; }
        @Override public T get() {
            var pending = loader;
            if (pending != null) {
                T result = pending.get();
                cached = result;
                loader = null;
            }
            return cached;
        }
    }
}
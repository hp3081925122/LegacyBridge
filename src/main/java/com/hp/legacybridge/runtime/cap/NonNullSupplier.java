package com.hp.legacybridge.runtime.cap;

@FunctionalInterface
public interface NonNullSupplier<T> {
    T get();
}
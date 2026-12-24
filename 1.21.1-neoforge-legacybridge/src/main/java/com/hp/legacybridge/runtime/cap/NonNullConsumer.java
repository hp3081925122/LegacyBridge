package com.hp.legacybridge.runtime.cap;

@FunctionalInterface
public interface NonNullConsumer<T> {
    void accept(T value);
}
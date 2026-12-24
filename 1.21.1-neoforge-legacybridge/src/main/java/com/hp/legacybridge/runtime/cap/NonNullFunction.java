package com.hp.legacybridge.runtime.cap;

@FunctionalInterface
public interface NonNullFunction<T,R> {
    R apply(T value);
}
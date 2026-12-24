package com.hp.legacybridge.runtime.cap;

@FunctionalInterface
public interface NonNullPredicate<T> {
    boolean test(T value);
}
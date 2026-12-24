package com.hp.legacybridge.runtime.cap;

import net.minecraft.core.Direction;

public interface ICapabilityProvider {
    <T> LazyOptional<T> getCapability(Capability<T> type, Direction side);
    default <T> LazyOptional<T> getCapability(Capability<T> type) { return getCapability(type,null); }
}
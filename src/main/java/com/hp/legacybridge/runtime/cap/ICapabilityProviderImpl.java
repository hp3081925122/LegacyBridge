package com.hp.legacybridge.runtime.cap;

public interface ICapabilityProviderImpl<B> extends ICapabilityProvider {
    boolean areCapsCompatible(CapabilityProvider<B> other);
    boolean areCapsCompatible(CapabilityDispatcher other);
    void invalidateCaps();
    void reviveCaps();
}
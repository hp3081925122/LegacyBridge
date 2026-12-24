package com.hp.legacybridge.runtime.cap;

import java.util.*;
import net.minecraft.resources.ResourceLocation;

public class AttachCapabilitiesEvent<T> extends GenericEvent<T> {
    private final T owner;
    private Map<ResourceLocation,ICapabilityProvider> attached;
    private List<Runnable> observers;
    public AttachCapabilitiesEvent(Class<T> type, T owner) {
        super(type);
        this.owner = Objects.requireNonNull(owner);
    }
    public T getObject() { return owner; }
    public void addCapability(ResourceLocation id, ICapabilityProvider provider) {
        if (attached == null) attached = new LinkedHashMap<>();
        if (attached.putIfAbsent(Objects.requireNonNull(id),Objects.requireNonNull(provider)) != null)
            throw new IllegalStateException("Duplicate legacy capability " + id + " on " + owner.getClass().getName());
    }
    public Map<ResourceLocation,ICapabilityProvider> getCapabilities() {
        return attached == null ? Map.of() : Collections.unmodifiableMap(attached);
    }
    public void addListener(Runnable task) {
        if (observers == null) observers = new ArrayList<>();
        observers.add(Objects.requireNonNull(task));
    }
    public List<Runnable> getListeners() {
        return observers == null ? List.of() : Collections.unmodifiableList(observers);
    }
    CapabilityDispatcher build(ICapabilityProvider parent) {
        if (parent == null && attached == null && observers == null) return null;
        return new CapabilityDispatcher(getCapabilities(),getListeners(),parent);
    }
}
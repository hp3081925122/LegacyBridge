package com.hp.legacybridge.runtime.cap;

import java.util.concurrent.ConcurrentHashMap;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

public enum CapabilityManager {
    INSTANCE;
    private static final ConcurrentHashMap<Class<?>,Capability<?>> TYPES = new ConcurrentHashMap<>();
    static String name(Class<?> raw) {
        return raw.getName().replace('.','/').replace("net/neoforged/neoforge/","net/minecraftforge/");
    }
    @SuppressWarnings("unchecked")
    static <T> Capability<T> lookup(Class<?> raw) {
        var entry = (Capability<T>)TYPES.computeIfAbsent(raw,t -> new Capability<>(name(t)));
        if (!entry.isRegistered() && raw.isAnnotationPresent(AutoRegisterCapability.class)) entry.registered();
        return entry;
    }
    public static <T> Capability<T> get(CapabilityToken<T> token) { return lookup(token.raw()); }
    public static void register(RegisterCapabilitiesEvent event, Class<?> raw) { lookup(raw).registered(); }
    static <T> Capability<T> builtin(Class<T> type) {
        Capability<T> entry = lookup(type);
        entry.registered();
        return entry;
    }
}
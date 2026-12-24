package com.hp.legacybridge.runtime.cap;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.common.NeoForge;

public final class CapabilityState {
    CapabilityDispatcher dispatch;
    boolean valid = true;
    boolean writing;

    <V> void attach(Class<V> base, Object owner, ICapabilityProvider primary, CompoundTag data) {
        var event = new AttachCapabilitiesEvent<>(base,base.cast(owner));
        if (CapabilitiesBridge.ATTACH) NeoForge.EVENT_BUS.post(event);
        dispatch = event.build(primary);
        if (data != null) load(data);
    }
    CompoundTag save() { return dispatch == null ? null : dispatch.serializeNBT(); }
    void load(CompoundTag data) { if (dispatch != null) dispatch.deserializeNBT(data); }
    private record Query(Capability<?> type, Direction direction) {}
    private Map<Query,LazyOptional<?>> nativeCache;

    <T> LazyOptional<T> lookup(Object owner, Capability<T> type, Direction side) {
        if (!valid) return LazyOptional.empty();
        if (type == ForgeCapabilities.ITEM_HANDLER && owner instanceof ContainerProvider container
                && owner instanceof net.minecraft.world.level.block.entity.BlockEntity be && !be.isRemoved()
                && CapabilitiesBridge.legacyContainer(be)) {
            boolean sided = side != null && be instanceof net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
            var slot = new Query(type,sided ? side : null);
            if (nativeCache == null) nativeCache = new HashMap<>();
            var handler = nativeCache.get(slot);
            if (handler == null || !handler.isPresent()) {
                handler = LazyOptional.of(() -> sided
                        ? new net.neoforged.neoforge.items.wrapper.SidedInvWrapper((net.minecraft.world.WorldlyContainer)be,side)
                        : container.createUnSidedHandler());
                nativeCache.put(slot,handler);
            }
            return handler.cast();
        }
        if (dispatch != null) {
            var match = dispatch.getCapability(type,side);
            if (match.isPresent()) return match;
        }
        if (CapabilitiesBridge.exporting(owner,type)) return LazyOptional.empty();
        var key = new Query(type,side);
        if (nativeCache != null) {
            var stored = nativeCache.get(key);
            if (stored != null && stored.isPresent()) return stored.cast();
        }
        T result = CapabilitiesBridge.query(owner,type,side);
        T nativeValue = result != null ? result : type.fallback(owner);
        if (nativeValue == null) return LazyOptional.empty();
        if (nativeCache == null) nativeCache = new HashMap<>();
        var answer = LazyOptional.of(() -> nativeValue);
        nativeCache.put(key,answer);
        return answer;
    }
    void invalidate() {
        if (!valid) return;
        valid = false;
        if (dispatch != null) dispatch.invalidate();
        invalidateNative();
    }
    void invalidateNative() {
        var values = nativeCache;
        nativeCache = null;
        if (values != null) values.values().forEach(LazyOptional::invalidate);
    }
}
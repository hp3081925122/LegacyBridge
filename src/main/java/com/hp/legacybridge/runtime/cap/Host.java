package com.hp.legacybridge.runtime.cap;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

public interface Host extends ICapabilityProviderImpl<Object> {
    CapabilityState legacybridge$current();
    void legacybridge$install(CapabilityState state);

    default CapabilityState legacybridge$state() {
        var current = legacybridge$current();
        if (current != null) return current;
        synchronized (this) {
            current = legacybridge$current();
            if (current == null) {
                current = new CapabilityState();
                legacybridge$install(current);
                try { CapabilitiesBridge.initialize(this,current); }
                catch (RuntimeException | Error ex) { legacybridge$install(null); throw ex; }
            }
            return current;
        }
    }
    @Override default <T> LazyOptional<T> getCapability(Capability<T> type, Direction side) {
        if ((Object)this instanceof ItemStack stack && stack.isEmpty()) return LazyOptional.empty();
        return legacybridge$state().lookup(this,type,side);
    }
    @Override default void invalidateCaps() {
        var state = legacybridge$current();
        if (state == null) legacybridge$install(state = new CapabilityState());
        state.invalidate();
        if (this instanceof BlockEntity be && be.hasLevel()) be.invalidateCapabilities();
    }
    @Override default void reviveCaps() {
        var state = legacybridge$current();
        if (state != null) state.valid = true;
    }
    default CapabilityDispatcher getCapabilities() { return legacybridge$state().dispatch; }
    @Override default boolean areCapsCompatible(CapabilityProvider<Object> other) {
        return areCapsCompatible(other.getCapabilities());
    }
    @Override default boolean areCapsCompatible(CapabilityDispatcher other) {
        var self = getCapabilities();
        return self == null ? other == null || other.areCompatible(null) : self.areCompatible(other);
    }
    default CompoundTag serializeCaps() {
        var state = legacybridge$current();
        return state == null ? null : state.save();
    }
    default void deserializeCaps(CompoundTag data) { legacybridge$state().load(data); }
    default CompoundTag writeCapsToNBT() { return serializeCaps(); }
    default void readCapsFromNBT(CompoundTag data) { deserializeCaps(data); }
}
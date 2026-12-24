package com.hp.legacybridge.runtime.cap;

import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/** 为直接继承旧能力基类的对象保存独立生命周期。游戏自带的对象由混入持有相同状态。 */
public abstract class CapabilityProvider<B> implements ICapabilityProviderImpl<B> {
    private final Class<B> base;
    private final boolean lazy;
    private final CapabilityState state = new CapabilityState();
    private Supplier<ICapabilityProvider> factory;
    private CompoundTag pending;
    private boolean ready;

    protected CapabilityProvider(Class<B> base) { this(base,false); }
    protected CapabilityProvider(Class<B> base, boolean lazy) { this.base = base; this.lazy = lazy; }
    Object owner() { return this; }
    protected final void gatherCapabilities() { gatherCapabilities((Supplier<ICapabilityProvider>)null); }
    protected final void gatherCapabilities(ICapabilityProvider primary) { gatherCapabilities(() -> primary); }
    protected final void gatherCapabilities(Supplier<ICapabilityProvider> primary) {
        factory = primary;
        if (!lazy || ready) initialize();
    }
    private void initialize() {
        ready = true;
        state.attach(base,owner(),factory == null ? null : factory.get(),pending);
        pending = null;
    }
    protected final CapabilityDispatcher getCapabilities() {
        if (lazy && !ready) initialize();
        return state.dispatch;
    }
    @Override public final boolean areCapsCompatible(CapabilityProvider<B> other) { return areCapsCompatible(other.getCapabilities()); }
    @Override public final boolean areCapsCompatible(CapabilityDispatcher other) {
        var own = getCapabilities();
        return own == null ? other == null || other.areCompatible(null) : own.areCompatible(other);
    }
    protected final CompoundTag serializeCaps() {
        if (lazy && !ready) return pending == null ? null : pending.copy();
        return state.save();
    }
    protected final void deserializeCaps(CompoundTag data) {
        if (lazy && !ready) pending = data.copy();
        else state.load(data);
    }
    @Override public void invalidateCaps() { getCapabilities(); state.invalidate(); }
    @Override public void reviveCaps() { state.valid = true; }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> type, Direction side) {
        return !state.valid || getCapabilities() == null ? LazyOptional.empty() : state.dispatch.getCapability(type,side);
    }
    public static class AsField<B> extends CapabilityProvider<B> {
        private final B target;
        public AsField(Class<B> base, B target) { this(base,target,false); }
        public AsField(Class<B> base, B target, boolean lazy) { super(base,lazy); this.target = target; }
        @Override Object owner() { return target; }
        public void initInternal() { gatherCapabilities(); }
        public CompoundTag serializeInternal() { return serializeCaps(); }
        public void deserializeInternal(CompoundTag data) { deserializeCaps(data); }
    }
}
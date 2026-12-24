package com.hp.legacybridge.runtime.cap;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.util.INBTSerializable;
import com.hp.legacybridge.runtime.Lookups;

/** 默认提供器先于外部附加项。无序列化能力的提供器不参与物品合并判定。 */
public final class CapabilityDispatcher implements ICapabilityProvider, INBTSerializable<CompoundTag> {
    private final ICapabilityProvider[] ordered;
    private final List<Runnable> invalidations;
    private final Map<String,INBTSerializable<Tag>> persistent = new LinkedHashMap<>();

    public CapabilityDispatcher(Map<ResourceLocation,ICapabilityProvider> source, List<Runnable> listeners) {
        this(source,listeners,null);
    }
    public CapabilityDispatcher(Map<ResourceLocation,ICapabilityProvider> source, List<Runnable> listeners, ICapabilityProvider primary) {
        var all = new ArrayList<ICapabilityProvider>(source.size() + 1);
        if (primary != null) collect(all,"Parent",primary);
        source.forEach((key,p) -> collect(all,key.toString(),p));
        ordered = all.toArray(ICapabilityProvider[]::new);
        invalidations = List.copyOf(listeners);
    }
    @SuppressWarnings("unchecked")
    private void collect(List<ICapabilityProvider> all, String key, ICapabilityProvider p) {
        all.add(p);
        if (p instanceof INBTSerializable<?> serial) persistent.put(key,(INBTSerializable<Tag>)serial);
    }
    @Override public <T> LazyOptional<T> getCapability(Capability<T> type, Direction direction) {
        for (var provider : ordered) {
            var answer = Objects.requireNonNull(provider.getCapability(type,direction),
                    () -> provider.getClass().getName() + " returned null for " + type);
            if (answer.isPresent()) return answer;
        }
        return LazyOptional.empty();
    }
    @Override public CompoundTag serializeNBT(HolderLookup.Provider context) {
        CompoundTag result = new CompoundTag();
        persistent.forEach((key,p) -> result.put(key,p.serializeNBT(context)));
        return result;
    }
    @Override public void deserializeNBT(HolderLookup.Provider context, CompoundTag data) {
        persistent.forEach((key,p) -> {
            var tag = data.get(key);
            if (tag != null) p.deserializeNBT(context,tag);
        });
    }
    public CompoundTag serializeNBT() { return serializeNBT(Lookups.provider()); }
    public void deserializeNBT(CompoundTag data) { deserializeNBT(Lookups.provider(),data); }
    public boolean areCompatible(CapabilityDispatcher other) {
        if (other == null) return persistent.isEmpty();
        return this == other || persistent.keySet().equals(other.persistent.keySet())
                && (persistent.isEmpty() || serializeNBT().equals(other.serializeNBT()));
    }
    boolean writesData() { return !persistent.isEmpty(); }
    public void invalidate() { invalidations.forEach(Runnable::run); }
}
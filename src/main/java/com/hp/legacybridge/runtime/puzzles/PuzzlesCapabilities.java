package com.hp.legacybridge.runtime.puzzles;

import com.hp.legacybridge.runtime.cap.CapabilityManager;
import com.hp.legacybridge.runtime.cap.CapabilityToken;
import fuzs.puzzleslib.api.capability.v3.CapabilityController;
import fuzs.puzzleslib.api.capability.v3.data.CapabilityComponent;
import java.util.*;
import java.util.function.Function;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/** 旧组件的工厂需要实体参数，在原生附件完成宿主绑定后构造。 */
public interface PuzzlesCapabilities {
    CapabilityController controller();

    static PuzzlesCapabilities from(String id) {
        var controller = CapabilityController.from(id);
        return () -> controller;
    }

    interface Component {
        default void write(CompoundTag tag) {}
        default void read(CompoundTag tag) {}
        default CompoundTag toCompoundTag() {
            var tag = new CompoundTag();
            write(tag);
            return tag;
        }
    }

    interface Key<C extends Component> {
        ResourceLocation getId();
        Class<C> getComponentClass();
        Optional<C> maybeGet(Object owner);
        default C get(Object owner) { return maybeGet(owner).orElse(null); }
        default C orThrow(Object owner) { return maybeGet(owner).orElseThrow(); }
        default boolean isProvidedBy(Object owner) { return maybeGet(owner).isPresent(); }
    }

    final class Attached<T extends Entity,C extends Component> extends CapabilityComponent<T> {
        private final Function<T,C> factory;
        private C component;
        Attached(Function<T,C> factory) { this.factory = factory; }
        @Override protected void initialize() { component = Objects.requireNonNull(factory.apply(getHolder())); }
        @Override public void write(CompoundTag tag, HolderLookup.Provider provider) { component.write(tag); }
        @Override public void read(CompoundTag tag, HolderLookup.Provider provider) { component.read(tag); }
    }

    @SuppressWarnings("unchecked")
    default <T extends Entity,C extends Component> Key<C> registerEntityCapability(
            String id, Class<C> component, Function<T,C> factory, Class<T> owner) {
        Class<Attached<T,C>> attached = (Class<Attached<T,C>>) (Class<?>) Attached.class;
        var key = controller().registerEntityCapability(id, attached, () -> new Attached<>(factory), owner);
        return new Key<>() {
            public ResourceLocation getId() { return key.identifier(); }
            public Class<C> getComponentClass() { return component; }
            public Optional<C> maybeGet(Object value) {
                if (!owner.isInstance(value)) return Optional.empty();
                return key.getIfProvided(value).map(wrapper -> wrapper.component);
            }
        };
    }

    final class Forge {
        private Forge() {}
        public static <C extends Component> void setCapabilityToken(Key<C> key, CapabilityToken<C> token) {
            CapabilityManager.get(token).bindFallback(key::get);
        }
    }
}

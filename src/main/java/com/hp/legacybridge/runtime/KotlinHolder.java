package com.hp.legacybridge.runtime;

import java.util.Objects;
import java.util.function.Supplier;
import kotlin.jvm.functions.Function0;
import kotlin.properties.ReadOnlyProperty;
import kotlin.reflect.KProperty;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.fml.config.ModConfig;

/** 仅由使用旧版 Kotlin 注册委托的模组加载。注册时保留工厂，绑定后再求值。 */
public final class KotlinHolder<V> implements ReadOnlyProperty<Object,V>, Supplier<V>, Function0<V> {
    private final DeferredHolder<? super V,V> holder;
    public KotlinHolder(DeferredHolder<? super V,V> holder) { this.holder = Objects.requireNonNull(holder); }
    public DeferredHolder<? super V,V> getRegistryObject() { return holder; }
    @Override public V getValue(Object owner, KProperty<?> property) { return holder.get(); }
    @Override public V invoke() { return holder.get(); }
    @Override public V get() { return holder.get(); }

    public static <T,V extends T> KotlinHolder<V> registerObject(DeferredRegister<T> register, String name, Function0<V> factory) {
        return new KotlinHolder<>(register.register(name, factory::invoke));
    }
    public static void registerConfig(ModConfig.Type type, ModConfigSpec spec) {
        Loading.get().registerConfig(type, spec);
    }
    public static void registerConfig(ModConfig.Type type, ModConfigSpec spec, String file) {
        Loading.get().registerConfig(type, spec, file);
    }
}

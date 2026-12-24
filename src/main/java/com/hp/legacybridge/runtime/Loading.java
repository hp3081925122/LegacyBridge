package com.hp.legacybridge.runtime;

import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import java.lang.reflect.Modifier;
import net.jodah.typetools.TypeResolver;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import org.slf4j.LoggerFactory;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;

/** 以当前正在构造的模组作为上下文，禁止跨模组共用事件总线。 */
public final class Loading {
    private final ModContainer container;
    private Loading(ModContainer container) { this.container = container; }
    public static Loading get() {
        return new Loading(ModLoadingContext.get().getActiveContainer());
    }
    public void registerConfig(ModConfig.Type type, IConfigSpec spec) { container.registerConfig(type,spec); }
    public void registerConfig(ModConfig.Type type, IConfigSpec spec,String file) { container.registerConfig(type,spec,file); }
    public net.neoforged.fml.javafmlmod.FMLModContainer getContainer() {
        return (net.neoforged.fml.javafmlmod.FMLModContainer)container;
    }
    public <T extends net.neoforged.fml.IExtensionPoint> void registerExtensionPoint(Class<T> type, Supplier<T> extension) {
        if (type.getName().equals("com.hp.legacybridge.runtime.ui.ConfigFactory")) ClientPoints.register(container,extension);
        container.registerExtensionPoint(type,extension);
    }
    public static <T> void register(RegisterEvent.RegisterHelper<T> helper,String id,T value) {
        helper.register(ResourceLocation.fromNamespaceAndPath(ModLoadingContext.get().getActiveNamespace(),id),value);
    }
    public static void accept(BuildCreativeModeTabContentsEvent event,Supplier<? extends ItemLike> entry) {
        event.accept(entry.get());
    }
    public static void accept(BuildCreativeModeTabContentsEvent event,Supplier<? extends ItemLike> entry,CreativeModeTab.TabVisibility visibility) {
        event.accept(entry.get(),visibility);
    }
    public IEventBus getModEventBus() {
        return Objects.requireNonNull(container.getEventBus(), "Missing mod event bus for " + container.getModId());
    }
    public static void registerConfig(ModLoadingContext context, ModConfig.Type type, IConfigSpec spec) {
        context.getActiveContainer().registerConfig(type, spec);
    }
    public static void registerConfig(ModLoadingContext context, ModConfig.Type type, IConfigSpec spec, String file) {
        context.getActiveContainer().registerConfig(type, spec, file);
    }
    public static <T extends net.neoforged.fml.IExtensionPoint> void registerExtensionPoint(
            ModLoadingContext context, Class<T> type, java.util.function.Supplier<T> extension) {
        if (type.getName().equals("com.hp.legacybridge.runtime.ui.ConfigFactory")) {
            ClientPoints.register(context.getActiveContainer(),extension);
        }
        context.getActiveContainer().registerExtensionPoint(type,extension);
    }
    private static final class ClientPoints {
        static void register(ModContainer owner, java.util.function.Supplier<?> extension) {
            owner.registerExtensionPoint(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class,
                    (java.util.function.Supplier<net.neoforged.neoforge.client.gui.IConfigScreenFactory>) () -> (net.neoforged.neoforge.client.gui.IConfigScreenFactory) extension.get());
        }
    }
    private static final ClassValue<Class<?>> STATIC_LISTENERS = new ClassValue<>() {
        @Override protected Class<?> computeValue(Class<?> type) {
            try {
                if (type.getDeclaredMethod("legacybridge$initializeSubscriber").isSynthetic())
                    return Class.forName(type.getName() + "$LegacyBridgeStaticEvents", true, type.getClassLoader());
            } catch (NoSuchMethodException ignored) {
            } catch (ClassNotFoundException error) { throw new IllegalStateException("Missing listener companion for " + type.getName(),error); }
            return type;
        }
    };
    public static void recordInitialization(String type) {
        LoggerFactory.getLogger("LegacyBridge").debug("Initialized legacy subscriber with static initializer only: {}",type);
    }
    public static void unregister(IEventBus bus, Object target) {
        bus.unregister(target instanceof Class<?> type ? STATIC_LISTENERS.get(type) : target);
    }
    public static void register(IEventBus bus, Object target) {
        boolean isClass = target instanceof Class<?>;
        if (isClass) target = STATIC_LISTENERS.get((Class<?>)target);
        Class<?> type = isClass ? (Class<?>) target : target.getClass();
        for (var method : type.getDeclaredMethods()) {
            if (method.isAnnotationPresent(SubscribeEvent.class) && Modifier.isStatic(method.getModifiers()) == isClass) {
                bus.register(target);
                return;
            }
        }
        LoggerFactory.getLogger("LegacyBridge").debug("Ignoring empty legacy event registration for {}", type.getName());
    }
    public static void addListener(IEventBus bus, Consumer<? extends Event> listener) {
        addListener(bus, EventPriority.NORMAL, false, listener);
    }
    public static void addListener(IEventBus bus, EventPriority priority, Consumer<? extends Event> listener) {
        addListener(bus, priority, false, listener);
    }
    public static void addListener(IEventBus bus, EventPriority priority, boolean canceled, Consumer<? extends Event> listener) {
        var type = TypeResolver.resolveRawArgument(Consumer.class, listener.getClass());
        if (type == null || !Event.class.isAssignableFrom(type)) {
            bus.addListener(priority, canceled, listener);
            return;
        }
        addListener(bus, priority, canceled, type.asSubclass(Event.class), listener);
    }
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void addListener(IEventBus bus, EventPriority priority, boolean canceled,
                                   Class<? extends Event> type, Consumer<? extends Event> listener) {
        if (Ticks.split(type)) {
            int count = 0;
            for (var child : type.getDeclaredClasses()) {
                if (!child.getSimpleName().equals("Pre") && !child.getSimpleName().equals("Post")) continue;
                if (!type.isAssignableFrom(child)) continue;
                bus.addListener(priority, canceled, (Class) child, (Consumer) listener);
                count++;
            }
            if (count != 2) throw new IllegalStateException("Unexpected tick event children: " + type);
            LoggerFactory.getLogger("LegacyBridge").debug("Bound pre/post listeners for {}", type.getName());
        } else bus.addListener(priority, canceled, (Class) type, (Consumer) listener);
    }
    public static boolean post(IEventBus bus, Event event) { return isCanceled(bus.post(event)); }
    public static boolean isCancelable(Event event) { return event instanceof ICancellableEvent; }
    public static boolean isCanceled(Event event) { return event instanceof ICancellableEvent c && c.isCanceled(); }
    public static void setCanceled(Event event, boolean cancel) {
        if (event instanceof ICancellableEvent c) c.setCanceled(cancel);
        else if (cancel) throw new UnsupportedOperationException("Event cannot be cancelled: " + event.getClass().getName());
    }
}
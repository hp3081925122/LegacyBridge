package com.hp.legacybridge.runtime.cap;

import java.lang.annotation.*;
import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.*;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import top.theillusivec4.curios.api.CuriosCapability;
import top.theillusivec4.curios.api.type.capability.ICurio;

/** 仅为实际含有旧物品提供器的整合包开启反向导出。外层订阅不引用可选前置类型。 */
@EventBusSubscriber(modid = "legacybridge", bus = EventBusSubscriber.Bus.MOD)
public final class CuriosExport {
    private CuriosExport() {}
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    public @interface Provider {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void register(RegisterCapabilitiesEvent event) {
        var mods = ModList.get();
        if (!mods.isLoaded("curios")) return;
        if (mods.getAllScanData().stream().anyMatch(data -> data.getAnnotatedBy(Provider.class,ElementType.TYPE).findAny().isPresent()))
            Items.register(event);
    }

    public static final class Items {
        public static final Capability<ICurio> ITEM = CapabilityManager.builtin(ICurio.class);
        private Items() {}
        public static ICapabilityProvider createCurioProvider(ICurio value) {
            var result = LazyOptional.of(() -> value);
            return new ICapabilityProvider() {
                @Override public <T> LazyOptional<T> getCapability(Capability<T> type, Direction side) {
                    return ITEM.orEmpty(type,result);
                }
            };
        }

        private record Query(ItemStack stack,Query previous) {}
        private static final ThreadLocal<Query> ACTIVE = new ThreadLocal<>();
        private static ICurio find(ItemStack stack,Void context) {
            if (!((Object)stack instanceof ICapabilityProvider provider)) return null;
            var last = ACTIVE.get();
            for (var q = last; q != null; q = q.previous()) if (q.stack() == stack) return null;
            ACTIVE.set(new Query(stack,last));
            try { return provider.getCapability(ITEM).orElse(null); }
            finally { if (last == null) ACTIVE.remove(); else ACTIVE.set(last); }
        }
        static void register(RegisterCapabilitiesEvent event) {
            // 旧附加事件允许跨模组增加能力。原生提供器先执行，本提供器只补充其未返回值的物品。
            var mods = new HashSet<>(Arrays.asList(System.getProperty("legacybridge.internal.mods","").split(",")));
            var items = BuiltInRegistries.ITEM.stream().filter(item -> item != net.minecraft.world.item.Items.AIR
                    && (CapabilitiesBridge.ATTACH || mods.contains(BuiltInRegistries.ITEM.getKey(item).getNamespace())))
                    .toArray(Item[]::new);
            if (items.length > 0) event.registerItem(CuriosCapability.ITEM,Items::find,items);
        }
    }
}

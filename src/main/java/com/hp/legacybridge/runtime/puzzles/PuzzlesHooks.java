package com.hp.legacybridge.runtime.puzzles;

import fuzs.puzzleslib.api.core.v1.*;
import fuzs.puzzleslib.api.event.v1.core.EventInvoker;
import fuzs.puzzleslib.api.event.v1.data.MutableFloat;
import fuzs.puzzleslib.api.event.v1.entity.player.AnvilEvents;
import java.lang.reflect.InvocationTargetException;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class PuzzlesHooks {
    private PuzzlesHooks() {}

    /** 新版的无参回调已经在加载事件的工作队列中执行。 */
    public interface Stage {
        Stage ACTIVE = Runnable::run;
        void enqueueWork(Runnable work);
    }

    public interface Anvil {
        EventInvoker<Anvil> EVENT = (phase, listener) -> AnvilEvents.USE.register(phase, listener::onAnvilRepair);
        void onAnvilRepair(Player player, ItemStack left, ItemStack right, ItemStack output, MutableFloat chance);
    }

    public static void construct(String id, Supplier<ModConstructor> factory, ContentRegistrationFlags[] flags) {
        var mod = withFlags(ModConstructor.class, factory.get(), flags);
        var pairing = mod.getPairingIdentifier();
        if (pairing == null) ModConstructor.construct(id, () -> mod);
        else ModConstructor.construct(pairing, () -> mod);
    }

    /** 实例自行声明的标志优先。仅在入口额外传入标志时包装一次。 */
    static <T extends BaseModConstructor> T withFlags(Class<T> api, T mod, ContentRegistrationFlags[] flags) {
        if (flags.length == 0 || mod.getContentRegistrationFlags().length != 0) return mod;
        var copy = flags.clone();
        return api.cast(java.lang.reflect.Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (proxy, method, args) -> {
            if (method.getName().equals("getContentRegistrationFlags")) return copy.clone();
            try { return method.invoke(mod, args); }
            catch (InvocationTargetException ex) { throw ex.getCause(); }
        }));
    }

    public static MinecraftServer getGameServer(Proxy proxy) {
        return CommonAbstractions.INSTANCE.getMinecraftServer();
    }

    public static boolean canEquip(CommonAbstractions platform, ItemStack stack, EquipmentSlot slot, Entity entity) {
        if (entity == null || entity instanceof LivingEntity) return platform.canEquip(stack, slot, (LivingEntity) entity);
        return false;
    }
}

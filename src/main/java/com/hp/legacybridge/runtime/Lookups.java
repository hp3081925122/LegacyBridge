package com.hp.legacybridge.runtime;

import com.hp.legacybridge.runtime.net.Buffers;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;

/** 优先使用本次载入或保存的上下文，其次才考虑当前服务器和已连接客户端。 */
public final class Lookups {
    private Lookups() {}
    public static com.google.gson.JsonElement toJsonTree(Component component) {
        return com.google.gson.JsonParser.parseString(Component.Serializer.toJson(component,provider()));
    }
    public static String toStableJson(Component component) { return net.minecraft.util.GsonHelper.toStableString(toJsonTree(component)); }
    private static final ThreadLocal<HolderLookup.Provider> CURRENT = new ThreadLocal<>();
    private static final class Fallback {
        static final RegistryAccess BUILTIN = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
    public static HolderLookup.Provider provider() {
        var context = CURRENT.get();
        if (context != null) return context;
        var active = Buffers.access();
        return active == RegistryAccess.EMPTY ? Fallback.BUILTIN : active;
    }
    public static HolderLookup.Provider enter(HolderLookup.Provider context) {
        var previous = CURRENT.get();
        CURRENT.set(context);
        return previous;
    }
    public static void leave(HolderLookup.Provider previous) {
        if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
    }
}
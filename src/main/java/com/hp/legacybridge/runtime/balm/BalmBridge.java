package com.hp.legacybridge.runtime.balm;

import com.hp.legacybridge.runtime.Loading;
import com.hp.legacybridge.runtime.cap.*;
import java.util.Locale;
import net.blay09.mods.balm.api.BalmRuntimeLoadContext;
import net.blay09.mods.balm.neoforge.NeoForgeLoadContext;
import net.blay09.mods.balm.neoforge.provider.NeoForgeBalmProviders;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.capabilities.BlockCapability;

public final class BalmBridge {
    private BalmBridge() {}
    public static BalmRuntimeLoadContext context() {
        return new NeoForgeLoadContext(Loading.get().getModEventBus());
    }

    /** 原生能力优先，旧模组通过令牌提供的方块能力保留方向查询。 */
    public static <T> void register(NeoForgeBalmProviders providers, Class<T> type, CapabilityToken<T> token) {
        var old = CapabilityManager.get(token);
        var id = ResourceLocation.fromNamespaceAndPath("legacybridge", "balm/" +
                type.getName().toLowerCase(Locale.ROOT).replace('$', '/'));
        providers.registerBlockProvider(type, BlockCapability.createSided(id, type));
        providers.registerFallbackBlockProvider(type, (entity, side) ->
                entity instanceof Host host ? host.getCapability(old, side).orElse(null) : null);
    }
}

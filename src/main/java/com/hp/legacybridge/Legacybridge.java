package com.hp.legacybridge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import org.slf4j.LoggerFactory;
import net.neoforged.neoforge.network.event.RegisterConfigurationTasksEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import com.hp.legacybridge.runtime.net.Channels;

@Mod(Legacybridge.MOD_ID)
public final class Legacybridge {
    public static final String MOD_ID = "legacybridge";

    public Legacybridge(IEventBus modEventBus, ModContainer modContainer) {
        com.hp.legacybridge.runtime.cap.CapabilitiesBridge.setup(modEventBus);
        com.hp.legacybridge.runtime.LegacyLoot.register(modEventBus);
        if (java.util.Arrays.asList(System.getProperty("legacybridge.internal.hooks","").split(",")).contains("Looting"))
            com.hp.legacybridge.runtime.event.Looting.bind();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.TagsUpdatedEvent.class,
                event -> com.hp.legacybridge.runtime.RegistryViews.invalidate());
        modEventBus.addListener(RegisterPayloadHandlersEvent.class, Channels::register);
        modEventBus.addListener(RegisterConfigurationTasksEvent.class, Channels::configure);
        modEventBus.addListener(FMLCommonSetupEvent.class, event -> com.hp.legacybridge.runtime.LegacyContent.finishStairs());
        modEventBus.addListener(FMLCommonSetupEvent.class, event ->
                LoggerFactory.getLogger("LegacyBridge").info("LegacyBridge runtime ready: {}", modContainer.getModId()));
    }
}

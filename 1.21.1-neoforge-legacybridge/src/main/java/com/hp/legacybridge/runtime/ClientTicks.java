package com.hp.legacybridge.runtime;

import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

public final class ClientTicks {
    private ClientTicks() {}
    public static Ticks.Phase phase(Event event) {
        return event instanceof ClientTickEvent.Pre || event instanceof RenderFrameEvent.Pre ? Ticks.Phase.START : Ticks.Phase.END;
    }
    public static Ticks.Kind type(Event event) {
        return event instanceof RenderFrameEvent ? Ticks.Kind.RENDER : Ticks.Kind.CLIENT;
    }
    public static float partial(RenderFrameEvent event) { return event.getPartialTick().getGameTimeDeltaPartialTick(false); }
}
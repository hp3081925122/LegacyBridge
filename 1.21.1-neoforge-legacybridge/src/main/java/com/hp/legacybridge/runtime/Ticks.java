package com.hp.legacybridge.runtime;

import net.neoforged.bus.api.Event;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.event.tick.*;

public final class Ticks {
    public enum Phase { START, END }
    public enum Kind { LEVEL, PLAYER, CLIENT, SERVER, RENDER }
    private Ticks() {}
    static boolean split(Class<?> type) {
        return type == ServerTickEvent.class || type == LevelTickEvent.class || type == PlayerTickEvent.class
                || type.getName().equals("net.neoforged.neoforge.client.event.ClientTickEvent")
                || type.getName().equals("net.neoforged.neoforge.client.event.RenderFrameEvent");
    }
    public static Phase phase(Event event) {
        if (event instanceof ServerTickEvent e) return e instanceof ServerTickEvent.Pre ? Phase.START : Phase.END;
        if (event instanceof LevelTickEvent e) return e instanceof LevelTickEvent.Pre ? Phase.START : Phase.END;
        if (event instanceof PlayerTickEvent e) return e instanceof PlayerTickEvent.Pre ? Phase.START : Phase.END;
        return ClientTicks.phase(event);
    }
    public static Kind type(Event event) {
        if (event instanceof ServerTickEvent) return Kind.SERVER;
        if (event instanceof LevelTickEvent) return Kind.LEVEL;
        if (event instanceof PlayerTickEvent) return Kind.PLAYER;
        return ClientTicks.type(event);
    }
    public static LogicalSide side(Event event) {
        if (event instanceof ServerTickEvent) return LogicalSide.SERVER;
        if (event instanceof LevelTickEvent tick) return tick.getLevel().isClientSide() ? LogicalSide.CLIENT : LogicalSide.SERVER;
        if (event instanceof PlayerTickEvent tick) return tick.getEntity().level().isClientSide() ? LogicalSide.CLIENT : LogicalSide.SERVER;
        return LogicalSide.CLIENT;
    }
}
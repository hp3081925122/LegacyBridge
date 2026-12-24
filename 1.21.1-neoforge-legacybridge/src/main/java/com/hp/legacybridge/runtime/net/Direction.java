package com.hp.legacybridge.runtime.net;

import net.neoforged.fml.LogicalSide;

public enum Direction {
    PLAY_TO_SERVER(LogicalSide.CLIENT), PLAY_TO_CLIENT(LogicalSide.SERVER),
    LOGIN_TO_SERVER(LogicalSide.CLIENT), LOGIN_TO_CLIENT(LogicalSide.SERVER);

    private final LogicalSide origin;
    Direction(LogicalSide origin) { this.origin = origin; }
    public LogicalSide getOriginationSide() { return origin; }
    public LogicalSide getReceptionSide() { return reply().origin; }
    public Direction reply() {
        return switch (this) {
            case PLAY_TO_CLIENT -> PLAY_TO_SERVER;
            case PLAY_TO_SERVER -> PLAY_TO_CLIENT;
            case LOGIN_TO_CLIENT -> LOGIN_TO_SERVER;
            case LOGIN_TO_SERVER -> LOGIN_TO_CLIENT;
        };
    }
}
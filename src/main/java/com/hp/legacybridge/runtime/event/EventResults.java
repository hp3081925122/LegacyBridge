package com.hp.legacybridge.runtime.event;

import com.google.common.collect.MapMaker;
import java.util.Map;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;

/** 用每个原生事件定义的结果类型；旧模组自定义事件在对象存活期间保留自己的三态结果。 */
public final class EventResults {
    private static final Map<Event,TriState> OTHERS = new MapMaker().weakKeys().makeMap();
    private EventResults() {}
    public static TriState getResult(Event event) {
        if (event instanceof MobSpawnEvent.SpawnPlacementCheck e) return switch (e.getResult()) {
            case SUCCEED -> TriState.TRUE;
            case FAIL -> TriState.FALSE;
            case DEFAULT -> TriState.DEFAULT;
        };
        if (event instanceof MobSpawnEvent.PositionCheck e) return switch (e.getResult()) {
            case SUCCEED -> TriState.TRUE;
            case FAIL -> TriState.FALSE;
            case DEFAULT -> TriState.DEFAULT;
        };
        if (event instanceof MobEffectEvent.Applicable e) return switch (e.getResult()) {
            case APPLY -> TriState.TRUE;
            case DO_NOT_APPLY -> TriState.FALSE;
            case DEFAULT -> TriState.DEFAULT;
        };
        return OTHERS.getOrDefault(event,TriState.DEFAULT);
    }
    public static void setResult(Event event,TriState choice) {
        if (event instanceof MobSpawnEvent.SpawnPlacementCheck e) e.setResult(switch (choice) {
            case TRUE -> MobSpawnEvent.SpawnPlacementCheck.Result.SUCCEED;
            case FALSE -> MobSpawnEvent.SpawnPlacementCheck.Result.FAIL;
            case DEFAULT -> MobSpawnEvent.SpawnPlacementCheck.Result.DEFAULT;
        });
        else if (event instanceof MobSpawnEvent.PositionCheck e) e.setResult(switch (choice) {
            case TRUE -> MobSpawnEvent.PositionCheck.Result.SUCCEED;
            case FALSE -> MobSpawnEvent.PositionCheck.Result.FAIL;
            case DEFAULT -> MobSpawnEvent.PositionCheck.Result.DEFAULT;
        });
        else if (event instanceof MobEffectEvent.Applicable e) e.setResult(switch (choice) {
            case TRUE -> MobEffectEvent.Applicable.Result.APPLY;
            case FALSE -> MobEffectEvent.Applicable.Result.DO_NOT_APPLY;
            case DEFAULT -> MobEffectEvent.Applicable.Result.DEFAULT;
        });
        else if (choice == TriState.DEFAULT) OTHERS.remove(event);
        else OTHERS.put(event,choice);
    }
}
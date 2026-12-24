package com.hp.legacybridge.mixin;

import net.minecraft.world.entity.*;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(value=SpawnPlacements.class,remap=false)
public interface PlacementAccessMixin {
    @Invoker("register")
    static <T extends Mob> void legacybridge$register(EntityType<T> type,SpawnPlacementType placement,Heightmap.Types height,
                                                    SpawnPlacements.SpawnPredicate<T> predicate) {
        throw new AssertionError("Spawn placement invoker was not transformed");
    }
}
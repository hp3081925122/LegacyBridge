package com.hp.legacybridge.mixin;

import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=PlayerAdvancements.class,remap=false)
public interface AdvancementAccessMixin {
    @Accessor("player") ServerPlayer legacybridge$player();
}
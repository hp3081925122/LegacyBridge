package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.MigrationApi;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import org.spongepowered.asm.mixin.*;

@Mixin(BaseContainerBlockEntity.class)
public abstract class NameContainerMixin implements MigrationApi.NamedContainer {
    @Shadow private Component name;
    @Override public void legacybridge$name(Component value) { name = value; }
}
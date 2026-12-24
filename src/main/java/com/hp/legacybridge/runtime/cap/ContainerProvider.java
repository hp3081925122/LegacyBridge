package com.hp.legacybridge.runtime.cap;

import net.minecraft.world.Container;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.items.*;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

public interface ContainerProvider {
    default IItemHandler createUnSidedHandler() {
        return this instanceof HopperBlockEntity hopper ? new VanillaHopperItemHandler(hopper) : new InvWrapper((Container)this);
    }
}
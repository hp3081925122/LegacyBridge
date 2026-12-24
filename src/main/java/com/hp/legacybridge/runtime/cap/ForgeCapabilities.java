package com.hp.legacybridge.runtime.cap;

import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.*;
import net.neoforged.neoforge.items.IItemHandler;

public final class ForgeCapabilities {
    private ForgeCapabilities() {}
    public static final Capability<IItemHandler> ITEM_HANDLER = CapabilityManager.builtin(IItemHandler.class);
    public static final Capability<IFluidHandler> FLUID_HANDLER = CapabilityManager.builtin(IFluidHandler.class);
    public static final Capability<IFluidHandlerItem> FLUID_HANDLER_ITEM = CapabilityManager.builtin(IFluidHandlerItem.class);
    public static final Capability<IEnergyStorage> ENERGY = CapabilityManager.builtin(IEnergyStorage.class);
}
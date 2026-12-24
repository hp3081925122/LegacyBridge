package com.hp.legacybridge.runtime.cap;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public interface ItemProvider {
    default ICapabilityProvider initCapabilities(ItemStack stack, CompoundTag data) { return null; }
}
package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.cap.ItemProvider;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Item.class)
public abstract class CapabilityItemMixin implements ItemProvider {}
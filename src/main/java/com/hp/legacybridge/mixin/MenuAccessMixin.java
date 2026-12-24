package com.hp.legacybridge.mixin;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MenuScreens.class)
public interface MenuAccessMixin {
    @Invoker("register")
    static void legacybridge$register(MenuType<?> type,MenuScreens.ScreenConstructor<?,?> screen) {
        throw new AssertionError("Menu screen invoker was not transformed");
    }
}
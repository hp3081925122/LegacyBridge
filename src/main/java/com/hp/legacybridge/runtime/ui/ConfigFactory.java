package com.hp.legacybridge.runtime.ui;

import java.util.function.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

public record ConfigFactory(BiFunction<Minecraft,Screen,Screen> screenFunction) implements IConfigScreenFactory {
    public ConfigFactory(Function<Screen,Screen> single) { this((mc,screen) -> single.apply(screen)); }
    @Override public Screen createScreen(ModContainer container, Screen parent) {
        return screenFunction.apply(Minecraft.getInstance(), parent);
    }
}
package com.hp.legacybridge.runtime.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** 兼容旧版输入和界面绘制，使用当前游戏自带的泥土纹理。 */
public final class Widgets {
    private Widgets() {}
    public static final ResourceLocation BACKGROUND_LOCATION = ResourceLocation.withDefaultNamespace("textures/block/dirt.png");
    public static void renderDirtBackground(Screen parent, GuiGraphics graphics) {
        graphics.setColor(0.25F,0.25F,0.25F,1.0F);
        try {
            graphics.blit(BACKGROUND_LOCATION, 0, 0, 0, 0F, 0F, parent.width, parent.height, 32, 32);
        } finally { graphics.setColor(1F,1F,1F,1F); }
        NeoForge.EVENT_BUS.post(new ScreenEvent.BackgroundRendered(parent, graphics));
    }
    public static void moveCursorTo(EditBox box, int index) { box.moveCursorTo(index,Screen.hasShiftDown()); }
    public static void moveCursorToStart(EditBox box) { box.moveCursorToStart(Screen.hasShiftDown()); }
    public static void moveCursorToEnd(EditBox box) { box.moveCursorToEnd(Screen.hasShiftDown()); }
    public static void moveCursor(EditBox box, int offset) { box.moveCursor(offset,Screen.hasShiftDown()); }
}
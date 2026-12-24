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
    public interface Clock { void legacybridge$tick(); }
    public static void tick(EditBox box) { ((Clock)box).legacybridge$tick(); }
    public static void setTooltipDelay(net.minecraft.client.gui.components.AbstractWidget widget,int ms) {
        widget.setTooltipDelay(java.time.Duration.ofMillis(ms));
    }
    public static void renderTexture(net.minecraft.client.gui.components.AbstractWidget widget,GuiGraphics g,
                                     ResourceLocation id,int x,int y,int u,int v,int step,int width,int height,int aw,int ah) {
        int state=!widget.isActive() ? 2 : widget.isHoveredOrFocused() ? 1 : 0;
        com.mojang.blaze3d.systems.RenderSystem.enableDepthTest();
        g.blit(id,x,y,(float)u,(float)(v+step*state),width,height,aw,ah);
    }

    public static void blitRepeating(GuiGraphics g,ResourceLocation id,int x,int y,int width,int height,int u,int v,int sw,int sh) {
        blitRepeating(g,id,x,y,width,height,u,v,sw,sh,256,256);
    }
    public static void blitRepeating(GuiGraphics g,ResourceLocation id,int x,int y,int width,int height,int u,int v,
                                     int sw,int sh,int aw,int ah) {
        if (width<=0 || height<=0 || sw<=0 || sh<=0) return;
        int cols=1+(width-1)/sw,rows=1+(height-1)/sh;
        // 均匀分配不足一格的像素，每个分片从原纹理中心裁取，避免末尾压缩整张图。
        for (int i=0,px=0;i<cols;i++) {
            int right=(int)((long)(i+1)*width/cols),w=right-px;
            for (int k=0,py=0;k<rows;k++) {
                int bottom=(int)((long)(k+1)*height/rows),h=bottom-py;
                g.blit(id,x+px,y+py,(float)(u+(sw-w)/2),(float)(v+(sh-h)/2),w,h,aw,ah);
                py=bottom;
            }
            px=right;
        }
    }
    public static void blitNineSliced(GuiGraphics g,ResourceLocation id,int x,int y,int w,int h,int border,int sw,int sh,int u,int v) {
        blitNineSliced(g,id,x,y,w,h,border,border,border,border,sw,sh,u,v);
    }
    public static void blitNineSliced(GuiGraphics g,ResourceLocation id,int x,int y,int w,int h,int bx,int by,int sw,int sh,int u,int v) {
        blitNineSliced(g,id,x,y,w,h,bx,by,bx,by,sw,sh,u,v);
    }
    public static void blitNineSliced(GuiGraphics g,ResourceLocation id,int x,int y,int w,int h,
                                      int left,int top,int right,int bottom,int sw,int sh,int u,int v) {
        left=Math.min(left,w/2);
        right=Math.min(right,w/2);
        top=Math.min(top,h/2);
        bottom=Math.min(bottom,h/2);
        if (w==sw && h==sh) { g.blit(id,x,y,u,v,w,h); return; }
        int[] dx={0,left,w-right,w},dy={0,top,h-bottom,h};
        int[] sx={0,left,sw-right,sw},sy={0,top,sh-bottom,sh};
        for (int a=0;a<3;a++) for (int b=0;b<3;b++) {
            blitRepeating(g,id,x+dx[a],y+dy[b],dx[a+1]-dx[a],dy[b+1]-dy[b],u+sx[a],v+sy[b],
                    sx[a+1]-sx[a],sy[b+1]-sy[b]);
        }
    }
    public static final ResourceLocation BACKGROUND_LOCATION = ResourceLocation.withDefaultNamespace("textures/block/dirt.png");
    public static void renderDirtBackground(Screen parent, GuiGraphics graphics) {
        graphics.setColor(0.25F,0.25F,0.25F,1.0F);
        try {
            graphics.blit(BACKGROUND_LOCATION, 0, 0, 0, 0F, 0F, parent.width, parent.height, 32, 32);
        } finally { graphics.setColor(1F,1F,1F,1F); }
        NeoForge.EVENT_BUS.post(new ScreenEvent.BackgroundRendered(parent, graphics));
    }
    public static void register(net.minecraft.world.inventory.MenuType<?> type,net.minecraft.client.gui.screens.MenuScreens.ScreenConstructor<?,?> screen) {
        com.hp.legacybridge.mixin.MenuAccessMixin.legacybridge$register(type,screen);
    }
    public static void renderBackground(Screen parent,GuiGraphics graphics) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        int x = (int)(mc.mouseHandler.xpos()*mc.getWindow().getGuiScaledWidth()/mc.getWindow().getScreenWidth());
        int y = (int)(mc.mouseHandler.ypos()*mc.getWindow().getGuiScaledHeight()/mc.getWindow().getScreenHeight());
        parent.renderBackground(graphics,x,y,mc.getTimer().getGameTimeDeltaPartialTick(false));
    }
    public static void moveCursorTo(EditBox box, int index) { box.moveCursorTo(index,Screen.hasShiftDown()); }
    public static void moveCursorToStart(EditBox box) { box.moveCursorToStart(Screen.hasShiftDown()); }
    public static void moveCursorToEnd(EditBox box) { box.moveCursorToEnd(Screen.hasShiftDown()); }
    public static void moveCursor(EditBox box, int offset) { box.moveCursor(offset,Screen.hasShiftDown()); }
}
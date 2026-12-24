package com.hp.legacybridge.runtime.ui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;

public class LegacyImageButton extends ImageButton {
    private final int u,v,step,atlasWidth,atlasHeight;
    private final ResourceLocation texture;
    public LegacyImageButton(int x,int y,int w,int h,int u,int v,ResourceLocation texture,Button.OnPress action) {
        this(x,y,w,h,u,v,h,texture,action);
    }
    public LegacyImageButton(int x,int y,int w,int h,int u,int v,int step,ResourceLocation texture,Button.OnPress action) {
        this(x,y,w,h,u,v,step,texture,256,256,action);
    }
    public LegacyImageButton(int x,int y,int w,int h,int u,int v,int step,ResourceLocation texture,int aw,int ah,Button.OnPress action) {
        this(x,y,w,h,u,v,step,texture,aw,ah,action,CommonComponents.EMPTY);
    }
    public LegacyImageButton(int x,int y,int w,int h,int u,int v,int step,ResourceLocation texture,int aw,int ah,
                             Button.OnPress action,Component label) {
        super(x,y,w,h,new WidgetSprites(texture,texture),action,label);
        this.u=u;
        this.v=v;
        this.step=step;
        this.texture=texture;
        atlasWidth=aw;
        atlasHeight=ah;
    }
    @Override public void renderWidget(GuiGraphics graphics,int mouseX,int mouseY,float partial) {
        Widgets.renderTexture(this,graphics,texture,getX(),getY(),u,v,step,getWidth(),getHeight(),atlasWidth,atlasHeight);
    }
}
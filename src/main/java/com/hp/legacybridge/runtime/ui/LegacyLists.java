package com.hp.legacybridge.runtime.ui;

import net.minecraft.client.*;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;

/** 分开保存旧版的屏幕高度和实际可滚动区域。新列表的高度等于原来的下边界减去上边界。 */
public final class LegacyLists {
    private LegacyLists() {}
    public interface Control {
        int legacybridge$screen();
        void legacybridge$screen(int height);
        void legacybridge$appearance(int part,boolean visible);
        void legacybridge$rowHeight(int height);
    }
    @SuppressWarnings("rawtypes")
    public abstract static class Basic<E> extends AbstractSelectionList {
        public Basic(Minecraft mc,int width,int height,int top,int bottom,int row) {
            super(mc,width,bottom-top,top,row);
            ((Control)this).legacybridge$screen(height);
        }
    }
    public abstract static class Entries<E extends ObjectSelectionList.Entry<E>> extends ObjectSelectionList<E> {
        public Entries(Minecraft mc,int width,int height,int top,int bottom,int row) {
            super(mc,width,bottom-top,top,row);
            ((Control)this).legacybridge$screen(height);
        }
    }
    public abstract static class Controls<E extends ContainerObjectSelectionList.Entry<E>> extends ContainerObjectSelectionList<E> {
        public Controls(Minecraft mc,int width,int height,int top,int bottom,int row) {
            super(mc,width,bottom-top,top,row);
            ((Control)this).legacybridge$screen(height);
        }
    }
    private static final class OptionsHost extends OptionsSubScreen {
        OptionsHost(Minecraft client,int width,int height) {
            super(client.screen,client.options,CommonComponents.EMPTY);
            this.width=width;
            this.height=height;
        }
        @Override protected void addOptions() { this.list=attached; }
        private OptionsList attached;
    }
    public static class Settings extends OptionsList {
        private final OptionsHost host;
        public Settings(Minecraft mc,int width,int height,int top,int bottom,int row) {
            this(mc,width,height,top,bottom,row,new OptionsHost(mc,width,height));
        }
        private Settings(Minecraft mc,int width,int height,int top,int bottom,int row,OptionsHost host) {
            super(mc,width,host);
            this.host=host;
            host.attached=this;
            ((Control)this).legacybridge$rowHeight(row);
            LegacyLists.updateSize(this,width,height,top,bottom);
        }
        void dimensions(int width,int height) {
            host.width=width;
            host.height=height;
        }
    }
    public static int addBig(OptionsList list,OptionInstance<?> option) {
        list.addBig(option);
        return list.children().size()-1;
    }
    public static void addSmall(OptionsList list,OptionInstance<?> first,OptionInstance<?> second) {
        if (second==null) list.addSmall(first); else list.addSmall(first,second);
    }
    public static void updateSize(AbstractSelectionList<?> list,int width,int height,int top,int bottom) {
        ((Control)list).legacybridge$screen(height);
        list.updateSizeAndPosition(width,bottom-top,top);
        if (list instanceof Settings s) s.dimensions(width,height);
    }
    public static void setLeftPos(AbstractSelectionList<?> list,int x) { list.setX(x); }
    public static int getTop(AbstractSelectionList<?> list) { return list.getY(); }
    public static int getLeft(AbstractSelectionList<?> list) { return list.getX(); }
    public static void setRenderSelection(AbstractSelectionList<?> list,boolean value) { ((Control)list).legacybridge$appearance(0,value); }
    public static void setRenderBackground(AbstractSelectionList<?> list,boolean value) { ((Control)list).legacybridge$appearance(1,value); }
    public static void setRenderTopAndBottom(AbstractSelectionList<?> list,boolean value) { ((Control)list).legacybridge$appearance(2,value); }
    public static int height(AbstractSelectionList<?> list) {
        int old=((Control)list).legacybridge$screen();
        return old<0 ? list.getHeight() : old;
    }
    public static int x0(AbstractSelectionList<?> list) { return list.getX(); }
    public static int x1(AbstractSelectionList<?> list) { return list.getRight(); }
    public static int y0(AbstractSelectionList<?> list) { return list.getY(); }
    public static int y1(AbstractSelectionList<?> list) { return list.getBottom(); }
    public static void height(AbstractSelectionList<?> list,int h) { ((Control)list).legacybridge$screen(h); }
    public static void x0(AbstractSelectionList<?> list,int x) {
        int right=list.getRight();
        list.setX(x); list.setWidth(right-x);
    }
    public static void y0(AbstractSelectionList<?> list,int y) {
        int bottom=list.getBottom();
        list.setY(y); list.setHeight(bottom-y);
    }
    public static void x1(AbstractSelectionList<?> list,int right) { list.setWidth(right-list.getX()); }
    public static void y1(AbstractSelectionList<?> list,int bottom) { list.setHeight(bottom-list.getY()); }
}
package com.hp.legacybridge.runtime.jade;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.component.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec2;
import snownee.jade.api.*;
import snownee.jade.api.callback.*;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.fluid.JadeFluidObject;
import snownee.jade.api.ui.*;
import snownee.jade.api.view.*;

/** 旧版提供者使用具体访问器，由编译器生成新版统一访问器的泛型桥接方法。 */
public final class JadeBridge {
    private JadeBridge() {}
    public static final ResourceLocation MC_CHICKEN_EGG = ResourceLocation.withDefaultNamespace("chicken_egg");

    public interface BlockProvider extends IBlockComponentProvider {
        @Override void appendTooltip(ITooltip tooltip,BlockAccessor accessor,IPluginConfig config);
        @Override default IElement getIcon(BlockAccessor accessor,IPluginConfig config,IElement current) {
            return IBlockComponentProvider.super.getIcon(accessor,config,current);
        }
    }
    public interface EntityProvider extends IEntityComponentProvider {
        @Override void appendTooltip(ITooltip tooltip,EntityAccessor accessor,IPluginConfig config);
        @Override default IElement getIcon(EntityAccessor accessor,IPluginConfig config,IElement current) {
            return IEntityComponentProvider.super.getIcon(accessor,config,current);
        }
    }
    public interface Groups<I,T> extends IServerExtensionProvider<T> {
        List<ViewGroup<T>> getGroups(ServerPlayer player,ServerLevel level,I target,boolean details);
        @Override @SuppressWarnings("unchecked")
        default List<ViewGroup<T>> getGroups(Accessor<?> accessor) {
            return getGroups((ServerPlayer)accessor.getPlayer(),(ServerLevel)accessor.getLevel(),(I)accessor.getTarget(),accessor.showDetails());
        }
    }
    public interface Collected extends JadeTooltipCollectedCallback {
        void onTooltipCollected(ITooltip tooltip, Accessor<?> accessor);
        @Override default void onTooltipCollected(IBoxElement box, Accessor<?> accessor) {
            onTooltipCollected(box.getTooltip(),accessor);
        }
    }
    public interface After extends JadeAfterRenderCallback {
        void afterRender(ITooltip tooltip,Rect2i area,GuiGraphics graphics,Accessor<?> accessor);
        @Override default void afterRender(IBoxElement box,TooltipRect area,GuiGraphics graphics,Accessor<?> accessor) {
            afterRender(box.getTooltip(),area.rect,graphics,accessor);
        }
    }
    public static void remove(ITooltip tooltip,ResourceLocation id) { tooltip.remove(id); }
    public static IElementHelper getElementHelper(ITooltip tooltip) {
        java.util.Objects.requireNonNull(tooltip);
        return IElementHelper.get();
    }
    public static IElement text(IElementHelper helper, Component text) { return helper.text(text); }
    public static ProgressStyle vertical(ProgressStyle style,boolean vertical) {
        return style.direction(vertical ? ScreenDirection.UP : ScreenDirection.RIGHT);
    }
    public static JadeFluidObject of(Fluid fluid,long amount,CompoundTag tag) {
        DataComponentPatch patch = tag==null || tag.isEmpty() ? DataComponentPatch.EMPTY :
                DataComponentPatch.builder().set(DataComponents.CUSTOM_DATA,CustomData.of(tag)).build();
        return JadeFluidObject.of(fluid,amount,patch);
    }
    public static CompoundTag getTag(JadeFluidObject fluid) {
        var data = fluid.getComponents().get(DataComponents.CUSTOM_DATA);
        return data == null ? null : data.map(CustomData::copyTag).orElse(null);
    }
    /** 旧箭头左右各有两像素留白，图形由当前 Jade 提供。 */
    public static final class Arrow extends Element {
        private final IElement arrow;
        public Arrow(float progress) { arrow = IElementHelper.get().progress(progress); }
        @Override public Vec2 getSize() { return new Vec2(26,16); }
        @Override public void render(GuiGraphics graphics,float x,float y,float width,float height) {
            arrow.render(graphics,x+2,y,22,16);
        }
    }
}

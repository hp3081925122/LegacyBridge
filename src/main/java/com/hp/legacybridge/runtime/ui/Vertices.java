package com.hp.legacybridge.runtime.ui;

import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.util.FastColor;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 新版缓冲区在下一顶点或提交批次时自动封口，旧版自定义接收器仍按其结束回调工作。 */
public final class Vertices {
    private Vertices() {}
    public static final VertexFormat POSITION_COLOR_TEX = VertexFormat.builder()
            .add("Position",VertexFormatElement.POSITION).add("Color",VertexFormatElement.COLOR).add("UV0",VertexFormatElement.UV0).build();
    private static final ThreadLocal<Map<VertexConsumer,Integer>> DEFAULTS = new ThreadLocal<>();
    private static final ThreadLocal<ModelView> MODEL = ThreadLocal.withInitial(ModelView::new);
    private static final class ModelView {
        final PoseStack view = new PoseStack();
        final Matrix4f initial = new Matrix4f();
        boolean used;
    }
    public static PoseStack getModelViewStack() {
        var state = MODEL.get();
        var nativeStack = RenderSystem.getModelViewStack();
        if (!state.used || !state.initial.equals(nativeStack)) {
            state.view.last().pose().set(nativeStack);
            state.initial.set(nativeStack);
        }
        state.used = true;
        return state.view;
    }
    public static void applyModelViewMatrix() {
        var state = MODEL.get();
        if (state.used) {
            var current = state.view.last().pose();
            RenderSystem.getModelViewStack().set(current);
            state.initial.set(current);
        }
        RenderSystem.applyModelViewMatrix();
    }
    public static void mulPoseMatrix(PoseStack stack, Matrix4f matrix) { stack.last().pose().mul(matrix); }
    public static float getFrameTime(Minecraft mc) { return mc.getTimer().getGameTimeDeltaPartialTick(false); }
    public static float getDeltaFrameTime(Minecraft mc) { return mc.getTimer().getGameTimeDeltaTicks(); }
    public static VertexConsumer getArmorFoilBuffer(MultiBufferSource source,RenderType layer,boolean item,boolean foil) {
        return ItemRenderer.getArmorFoilBuffer(source,layer,foil);
    }
    static int argb(int r,int g,int b,int a) { return FastColor.ARGB32.color(a,r,g,b); }
    public static int pack(float r,float g,float b,float a) {
        return argb((int)(r*255.0F),(int)(g*255.0F),(int)(b*255.0F),(int)(a*255.0F));
    }
    public static float red(int color) { return FastColor.ARGB32.red(color)/255.0F; }
    public static float green(int color) { return FastColor.ARGB32.green(color)/255.0F; }
    public static float blue(int color) { return FastColor.ARGB32.blue(color)/255.0F; }
    public static float alpha(int color) { return FastColor.ARGB32.alpha(color)/255.0F; }
    private static VertexConsumer start(VertexConsumer target,VertexConsumer next) {
        var defaults = DEFAULTS.get();
        if (defaults != null) {
            Integer color = defaults.get(target);
            if (color != null) next.setColor(color);
        }
        return next;
    }
    public static VertexConsumer vertex(VertexConsumer target,double x,double y,double z) {
        if (target instanceof LegacyVertex legacy) return legacy.vertex(x,y,z);
        return start(target,target.addVertex((float)x,(float)y,(float)z));
    }
    public static VertexConsumer vertex(VertexConsumer target,Matrix4f pose,float x,float y,float z) {
        return start(target,target.addVertex(pose,x,y,z));
    }
    public static VertexConsumer color(VertexConsumer target,int color) { return target.setColor(color); }
    public static VertexConsumer color(VertexConsumer target,int r,int g,int b,int a) { return target.setColor(r,g,b,a); }
    public static VertexConsumer color(VertexConsumer target,float r,float g,float b,float a) { return target.setColor(r,g,b,a); }
    public static VertexConsumer uv(VertexConsumer target,float u,float v) { return target.setUv(u,v); }
    public static VertexConsumer uv2(VertexConsumer target,int light) { return target.setLight(light); }
    public static VertexConsumer uv2(VertexConsumer target,int x,int y) { return target.setUv2(x,y); }
    public static VertexConsumer overlayCoords(VertexConsumer target,int value) { return target.setOverlay(value); }
    public static VertexConsumer overlayCoords(VertexConsumer target,int x,int y) { return target.setUv1(x,y); }
    public static VertexConsumer normal(VertexConsumer target,float x,float y,float z) { return target.setNormal(x,y,z); }
    public static VertexConsumer normal(VertexConsumer target,Matrix3f matrix,float x,float y,float z) {
        var result = matrix.transform(new Vector3f(x,y,z));
        return target.setNormal(result.x(),result.y(),result.z());
    }
    public static void vertex(VertexConsumer target,float x,float y,float z,float r,float g,float b,float a,
                              float u,float v,int overlay,int light,float nx,float ny,float nz) {
        target.addVertex(x,y,z,pack(r,g,b,a),u,v,overlay,light,nx,ny,nz);
    }
    public static void putBulkData(VertexConsumer target,PoseStack.Pose pose,BakedQuad quad,float r,float g,float b,int light,int overlay) {
        target.putBulkData(pose,quad,r,g,b,1F,light,overlay);
    }
    public static void putBulkData(VertexConsumer target,PoseStack.Pose pose,BakedQuad quad,float[] shade,float r,float g,float b,int[] light,int overlay,boolean tint) {
        target.putBulkData(pose,quad,shade,r,g,b,1F,light,overlay,tint);
    }
    public static void endVertex(VertexConsumer target) {
        if (target instanceof LegacyVertex legacy) legacy.endVertex();
    }
    public static void defaultColor(VertexConsumer target,int r,int g,int b,int a) {
        if (target instanceof LegacyVertex legacy) { legacy.defaultColor(r,g,b,a); return; }
        if (target instanceof LegacyBuffer legacy) { legacy.defaultColor(r,g,b,a); return; }
        var defaults = DEFAULTS.get();
        if (defaults == null) DEFAULTS.set(defaults = new IdentityHashMap<>());
        defaults.put(target,argb(r,g,b,a));
    }
    public static void unsetDefaultColor(VertexConsumer target) {
        if (target instanceof LegacyVertex legacy) { legacy.unsetDefaultColor(); return; }
        if (target instanceof LegacyBuffer legacy) { legacy.unsetDefaultColor(); return; }
        var defaults = DEFAULTS.get();
        if (defaults != null && defaults.remove(target) != null && defaults.isEmpty()) DEFAULTS.remove();
    }
}
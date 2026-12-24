package com.hp.legacybridge.runtime.ui;

import com.mojang.blaze3d.vertex.*;
import java.lang.ref.*;
import java.nio.ByteBuffer;
import java.util.*;
import net.minecraft.client.renderer.*;

/** 旧版构建器可反复开始批次，新版按批次创建。只为每个旧构建器分配一次原生存储。 */
public final class LegacyBuffer implements VertexConsumer {
    private static final Cleaner CLEANER = Cleaner.create();
    private static final Map<Tesselator,LegacyBuffer> BATCHES = new WeakHashMap<>();
    private final ByteBufferBuilder memory;
    private BufferBuilder current;
    private ArrayList<BufferBuilder> cloth;
    private VertexSorting sorting;
    private boolean empty = true;
    private int fallback;
    private boolean hasDefault;

    public LegacyBuffer(int size) {
        memory = new ByteBufferBuilder(Math.max(256,Math.multiplyExact(size,6)));
        CLEANER.register(this,memory::close);
    }
    public static synchronized LegacyBuffer getBuilder(Tesselator tess) {
        return BATCHES.computeIfAbsent(tess,ignored -> new LegacyBuffer(131072));
    }
    public static void end(Tesselator tess) { drawWithShader(getBuilder(tess).end()); }

    public void begin(VertexFormat.Mode mode, VertexFormat layout) {
        if (current != null) throw new IllegalStateException("Buffer already building");
        current = new BufferBuilder(memory,mode,layout);
        sorting = null;
        empty = true;
    }
    // 只在进入旧列表回调时借用原生批次，嵌套回调返回后恢复原批次。旧包自己开启的批次优先。
    public void enterCloth(BufferBuilder batch) {
        if (cloth == null) cloth = new ArrayList<>(2);
        cloth.add(batch);
    }
    public void exitCloth() { cloth.removeLast(); }
    public BufferBuilder clothBatch() { return active(); }
    private BufferBuilder active() {
        if (current != null) return current;
        if (cloth != null && !cloth.isEmpty() && cloth.getLast() != null) return cloth.getLast();
        throw new IllegalStateException("Buffer is not building");
    }
    public boolean building() { return current != null; }
    public void setQuadSorting(VertexSorting order) { sorting = order; }
    public boolean isCurrentBatchEmpty() { return empty; }
    public RenderedBuffer endOrDiscardIfEmpty() {
        var data = end();
        if (data.isEmpty()) { data.release(); return null; }
        return data;
    }
    public RenderedBuffer end() {
        // 外部传入的缓冲区由原生调用方提交，不在旧回调中提前关闭。
        if (current == null) throw new IllegalStateException("No owned buffer to finish");
        var mesh = current.build();
        current = null;
        if (sorting != null && mesh != null) mesh.sortQuads(memory,sorting);
        sorting = null;
        empty = true;
        return new RenderedBuffer(mesh);
    }
    public void clear() { current = null; sorting = null; memory.clear(); empty = true; }
    public void discard() { current = null; sorting = null; memory.discard(); empty = true; }
    public void defaultColor(int r,int g,int b,int a) { hasDefault = true; fallback = Vertices.argb(r,g,b,a); }
    public void unsetDefaultColor() { hasDefault = false; }
    @Override public VertexConsumer addVertex(float x,float y,float z) {
        active().addVertex(x,y,z);
        if (hasDefault) active().setColor(fallback);
        empty = false;
        return this;
    }
    @Override public VertexConsumer setColor(int r,int g,int b,int a) {
        if (hasDefault) throw new IllegalStateException("Default color already set");
        active().setColor(r,g,b,a);
        return this;
    }
    @Override public VertexConsumer setUv(float u,float v) { active().setUv(u,v); return this; }
    @Override public VertexConsumer setUv1(int u,int v) { active().setUv1(u,v); return this; }
    @Override public VertexConsumer setUv2(int u,int v) { active().setUv2(u,v); return this; }
    @Override public VertexConsumer setNormal(float x,float y,float z) { active().setNormal(x,y,z); return this; }

    public final class RenderedBuffer {
        private final MeshData mesh;
        private boolean released;
        RenderedBuffer(MeshData data) { this.mesh = data; }
        private MeshData data() {
            if (released) throw new IllegalStateException("Legacy render batch was already consumed");
            return mesh;
        }
        public boolean isEmpty() { return data() == null; }
        public ByteBuffer vertexBuffer() { return data() == null ? ByteBuffer.allocate(0) : mesh.vertexBuffer(); }
        public ByteBuffer indexBuffer() { return data() == null ? null : mesh.indexBuffer(); }
        public MeshData.DrawState drawState() { return data().drawState(); }
        private MeshData take() { var result = data(); released = true; return result; }
        public void release() { var result = take(); if (result != null) result.close(); }
    }
    private static void draw(RenderedBuffer result, boolean shader) {
        if (!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThreadOrInit()) {
            com.mojang.blaze3d.systems.RenderSystem.recordRenderCall(() -> draw(result,shader));
            return;
        }
        var mesh = result.take();
        if (mesh == null) return;
        if (shader) BufferUploader.drawWithShader(mesh);
        else BufferUploader.draw(mesh);
        Reference.reachabilityFence(result);
    }
    public static void drawWithShader(RenderedBuffer result) { draw(result,true); }
    public static void draw(RenderedBuffer result) { draw(result,false); }
    public static void upload(VertexBuffer buffer, RenderedBuffer result) {
        var mesh = result.take();
        if (mesh != null) buffer.upload(mesh);
        Reference.reachabilityFence(result);
    }
    public static MultiBufferSource.BufferSource immediate(LegacyBuffer buffer) {
        var source = MultiBufferSource.immediate(buffer.memory);
        CLEANER.register(source,() -> Reference.reachabilityFence(buffer));
        return source;
    }
    public static MultiBufferSource.BufferSource immediateWithBuffers(Map<RenderType,LegacyBuffer> layers, LegacyBuffer other) {
        var converted = new LinkedHashMap<RenderType,ByteBufferBuilder>();
        layers.forEach((type,buffer) -> converted.put(type,buffer.memory));
        var source = MultiBufferSource.immediateWithBuffers(converted,other.memory);
        var retained = new ArrayList<>(layers.values());
        retained.add(other);
        CLEANER.register(source,() -> Reference.reachabilityFence(retained));
        return source;
    }
}
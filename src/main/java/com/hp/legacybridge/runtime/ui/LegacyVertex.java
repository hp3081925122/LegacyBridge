package com.hp.legacybridge.runtime.ui;

import com.mojang.blaze3d.vertex.VertexConsumer;

public interface LegacyVertex extends VertexConsumer {
    VertexConsumer vertex(double x,double y,double z);
    VertexConsumer color(int r,int g,int b,int a);
    VertexConsumer uv(float u,float v);
    VertexConsumer overlayCoords(int x,int y);
    VertexConsumer uv2(int x,int y);
    VertexConsumer normal(float x,float y,float z);
    void defaultColor(int r,int g,int b,int a);
    void unsetDefaultColor();
    void endVertex();
    @Override default VertexConsumer addVertex(float x,float y,float z) { return vertex(x,y,z); }
    @Override default VertexConsumer setColor(int r,int g,int b,int a) { return color(r,g,b,a); }
    @Override default VertexConsumer setUv(float u,float v) { return uv(u,v); }
    @Override default VertexConsumer setUv1(int x,int y) { return overlayCoords(x,y); }
    @Override default VertexConsumer setUv2(int x,int y) { return uv2(x,y); }
    @Override default VertexConsumer setNormal(float x,float y,float z) { return normal(x,y,z); }
    @Override default void addVertex(float x,float y,float z,int c,float u,float v,int overlay,int light,float nx,float ny,float nz) {
        VertexConsumer.super.addVertex(x,y,z,c,u,v,overlay,light,nx,ny,nz);
        endVertex();
    }
}
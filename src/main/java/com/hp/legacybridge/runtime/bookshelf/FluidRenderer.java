package com.hp.legacybridge.runtime.bookshelf;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

public interface FluidRenderer {
    static FluidRenderer get() { return Box.INSTANCE; }
    void renderFluidBox(PoseStack pose, FluidState fluid, Level level, BlockPos pos, MultiBufferSource buffers, int light, int overlay);

    final class Box implements FluidRenderer {
        static final Box INSTANCE = new Box();
        // 每个顶点用三个位表示单位立方体的坐标，按外侧逆时针排列。
        private static final int[][] FACES = {
            {0,-1,0, 0,1,5,4}, {0,1,0, 6,7,3,2},
            {0,0,-1, 1,0,2,3}, {0,0,1, 4,5,7,6},
            {-1,0,0, 0,4,6,2}, {1,0,0, 5,1,3,7}
        };
        public void renderFluidBox(PoseStack pose, FluidState fluid, Level level, BlockPos pos, MultiBufferSource buffers,
                                   int light, int overlay) {
            var extension = IClientFluidTypeExtensions.of(fluid);
            var texture = extension.getStillTexture();
            if (texture == null) return;
            var sprite = Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(texture);
            int tint = extension.getTintColor(fluid, level, pos);
            var out = buffers.getBuffer(RenderType.translucent());
            var transform = pose.last();
            for (int[] face : FACES) for (int i = 0; i < 4; i++) {
                int bits = face[3 + i];
                out.addVertex(transform, bits & 1, bits >> 1 & 1, bits >> 2 & 1).setColor(tint)
                        .setUv(i == 0 || i == 3 ? sprite.getU0() : sprite.getU1(), i < 2 ? sprite.getV1() : sprite.getV0())
                        .setOverlay(overlay).setLight(light).setNormal(transform, face[0], face[1], face[2]);
            }
        }
    }
}

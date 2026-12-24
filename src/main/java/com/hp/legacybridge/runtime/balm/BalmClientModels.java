package com.hp.legacybridge.runtime.balm;

import java.util.*;
import java.util.function.*;
import net.blay09.mods.balm.api.DeferredObject;
import net.blay09.mods.balm.api.client.rendering.BalmModels;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

public final class BalmClientModels {
    private BalmClientModels() {}

    // 旧界面通过贴图路径识别配方书按钮，新版改用了图集精灵。
    public static ResourceLocation legacyTexture(net.minecraft.client.gui.components.WidgetSprites sprites) {
        if (sprites == null) return null;
        var id = sprites.enabled();
        return id.equals(ResourceLocation.withDefaultNamespace("recipe_book/button"))
                ? ResourceLocation.withDefaultNamespace("textures/gui/recipe_button.png") : id;
    }
    private record Selector(Function<BlockState,ResourceLocation> original, ResourceLocation[] variants)
            implements Function<BlockState,ResourceLocation> {
        public ResourceLocation apply(BlockState state) { return original.apply(state); }
    }

    /** 旧选择器捕获的模型名必须在烘焙前交给新版 Balm。 */
    public static Function<BlockState,ResourceLocation> selector(Function<BlockState,ResourceLocation> function,
            ResourceLocation[] variants) {
        return new Selector(function, variants);
    }

    public static DeferredObject<BakedModel> retexture(BalmModels models, ResourceLocation id, Map<String,String> textures) {
        return models.retexture(ModelResourceLocation.standalone(id), textures);
    }

    public static DeferredObject<BakedModel> loadDynamicModel(BalmModels models, ResourceLocation id,
            Function<BlockState,ResourceLocation> select, Function<BlockState,Map<String,String>> textures,
            BiConsumer<BlockState,Matrix4f> transform) {
        return loadDynamicModel(models, id, select, textures, transform, Collections.emptyList());
    }

    public static DeferredObject<BakedModel> loadDynamicModel(BalmModels models, ResourceLocation id,
            Function<BlockState,ResourceLocation> select, Function<BlockState,Map<String,String>> textures,
            BiConsumer<BlockState,Matrix4f> transform, List<RenderType> layers) {
        var base = ModelResourceLocation.standalone(id);
        var variants = new LinkedHashSet<ModelResourceLocation>();
        variants.add(base);
        if (select instanceof Selector captured) for (var variant : captured.variants())
            variants.add(ModelResourceLocation.standalone(variant));
        return models.loadDynamicModel(base, variants, select == null ? null : select.andThen(ModelResourceLocation::standalone),
                textures, transform, layers);
    }
}

package com.hp.legacybridge.runtime.ui;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.LoggerFactory;

/** 仅在缺少旧图集时，根据当前资源包的界面精灵在内存中重建对应坐标。 */
@EventBusSubscriber(modid="legacybridge",value=Dist.CLIENT)
public final class HudIcons {
    private HudIcons() {}
    private record Icon(String path,int x,int y,int width,int height) {}
    private static final ResourceLocation TARGET = ResourceLocation.withDefaultNamespace("textures/gui/icons.png");
    private static final Icon[] ICONS = {
        new Icon("hud/crosshair",0,0,15,15),
        new Icon("hud/experience_bar_background",0,64,182,5),
        new Icon("hud/experience_bar_progress",0,69,182,5),
        new Icon("hud/jump_bar_cooldown",0,74,182,5),
        new Icon("hud/jump_bar_background",0,84,182,5),
        new Icon("hud/jump_bar_progress",0,89,182,5),
        new Icon("hud/hotbar_attack_indicator_background",0,94,18,18),
        new Icon("hud/heart/container",16,0,9,9),
        new Icon("hud/armor_empty",16,9,9,9),
        new Icon("hud/air",16,18,9,9),
        new Icon("hud/food_empty",16,27,9,9),
        new Icon("hud/heart/container_hardcore",16,45,9,9),
        new Icon("hud/hotbar_attack_indicator_progress",18,94,18,18),
        new Icon("hud/heart/container_blinking",25,0,9,9),
        new Icon("hud/armor_half",25,9,9,9),
        new Icon("hud/air_bursting",25,18,9,9),
        new Icon("hud/heart/container_hardcore_blinking",25,45,9,9),
        new Icon("hud/armor_full",34,9,9,9),
        new Icon("hud/crosshair_attack_indicator_background",36,94,16,4),
        new Icon("hud/heart/container_blinking",43,0,9,9),
        new Icon("hud/armor_full",43,9,9,9),
        new Icon("hud/heart/container_hardcore_blinking",43,45,9,9),
        new Icon("hud/heart/full",52,0,9,9),
        new Icon("hud/heart/vehicle_container",52,9,9,9),
        new Icon("hud/food_full",52,27,9,9),
        new Icon("hud/heart/hardcore_full",52,45,9,9),
        new Icon("hud/crosshair_attack_indicator_progress",52,94,16,4),
        new Icon("hud/heart/half",61,0,9,9),
        new Icon("hud/heart/container_blinking",61,9,9,9),
        new Icon("hud/food_half",61,27,9,9),
        new Icon("hud/heart/hardcore_half",61,45,9,9),
        new Icon("hud/crosshair_attack_indicator_full",68,94,16,16),
        new Icon("hud/heart/full_blinking",70,0,9,9),
        new Icon("hud/heart/hardcore_full_blinking",70,45,9,9),
        new Icon("hud/heart/half_blinking",79,0,9,9),
        new Icon("hud/heart/container_blinking",79,9,9,9),
        new Icon("hud/heart/hardcore_half_blinking",79,45,9,9),
        new Icon("hud/heart/poisoned_full",88,0,9,9),
        new Icon("hud/heart/vehicle_full",88,9,9,9),
        new Icon("hud/food_full_hunger",88,27,9,9),
        new Icon("hud/heart/poisoned_hardcore_full",88,45,9,9),
        new Icon("hud/heart/poisoned_half",97,0,9,9),
        new Icon("hud/heart/vehicle_half",97,9,9,9),
        new Icon("hud/food_half_hunger",97,27,9,9),
        new Icon("hud/heart/poisoned_hardcore_half",97,45,9,9),
        new Icon("hud/heart/poisoned_full_blinking",106,0,9,9),
        new Icon("hud/heart/poisoned_hardcore_full_blinking",106,45,9,9),
        new Icon("hud/heart/poisoned_half_blinking",115,0,9,9),
        new Icon("hud/heart/poisoned_hardcore_half_blinking",115,45,9,9),
        new Icon("hud/heart/withered_full",124,0,9,9),
        new Icon("hud/heart/withered_hardcore_full",124,45,9,9),
        new Icon("hud/heart/withered_half",133,0,9,9),
        new Icon("hud/food_empty_hunger",133,27,9,9),
        new Icon("hud/heart/withered_hardcore_half",133,45,9,9),
        new Icon("hud/heart/withered_full_blinking",142,0,9,9),
        new Icon("hud/heart/withered_hardcore_full_blinking",142,45,9,9),
        new Icon("hud/heart/withered_half_blinking",151,0,9,9),
        new Icon("hud/heart/withered_hardcore_half_blinking",151,45,9,9),
        new Icon("hud/heart/absorbing_full",160,0,9,9),
        new Icon("hud/heart/absorbing_hardcore_full",160,45,9,9),
        new Icon("hud/heart/absorbing_half",169,0,9,9),
        new Icon("hud/heart/absorbing_hardcore_half",169,45,9,9),
        new Icon("hud/heart/frozen_full",178,0,9,9),
        new Icon("hud/heart/frozen_hardcore_full",178,45,9,9),
        new Icon("hud/heart/frozen_half",187,0,9,9),
        new Icon("hud/heart/frozen_hardcore_half",187,45,9,9),
    };
    private static boolean active;
    @SubscribeEvent public static void register(RegisterClientReloadListenersEvent event) {
        if (Arrays.asList(System.getProperty("legacybridge.internal.hooks","").split(",")).contains("Icons"))
            event.registerReloadListener((ResourceManagerReloadListener)HudIcons::rebuild);
    }
    private static void rebuild(ResourceManager manager) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (active) { textures.release(TARGET); active = false; }
        if (manager.getResource(TARGET).isPresent()) return;
        NativeImage image = new NativeImage(256,256,true);
        int loaded = 0;
        try {
            for (var icon : ICONS) {
                var id = ResourceLocation.withDefaultNamespace("textures/gui/sprites/" + icon.path + ".png");
                try (var input = manager.open(id); var sprite = NativeImage.read(input)) {
                    for (int row = 0; row < icon.height; row++) for (int column = 0; column < icon.width; column++)
                        image.setPixelRGBA(icon.x+column,icon.y+row,
                                sprite.getPixelRGBA(column*sprite.getWidth()/icon.width,row*sprite.getHeight()/icon.height));
                    loaded++;
                } catch (IOException ex) {
                    LoggerFactory.getLogger("LegacyBridge").warn("Missing legacy HUD source: {}",id,ex);
                }
            }
            textures.register(TARGET,new DynamicTexture(image));
            active = true;
            LoggerFactory.getLogger("LegacyBridge").debug("Mapped {} HUD sprite regions from active packs",loaded);
        } finally { if (!active) image.close(); }
    }
}
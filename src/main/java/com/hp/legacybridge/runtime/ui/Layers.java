package com.hp.legacybridge.runtime.ui;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.client.gui.GuiLayerManager;

public final class Layers {
    private Layers() {}
    @FunctionalInterface public interface Overlay {
        void render(Gui gui,GuiGraphics graphics,float partial,int width,int height);
    }
    public record Named(ResourceLocation id,Overlay overlay) {}
    public enum Vanilla {
        VIGNETTE("camera_overlays"), SPYGLASS("camera_overlays"), HELMET("camera_overlays"), FROSTBITE("camera_overlays"),
        PORTAL("camera_overlays"), HOTBAR, CROSSHAIR, BOSS_EVENT_PROGRESS("boss_overlay"), PLAYER_HEALTH,
        ARMOR_LEVEL, FOOD_LEVEL, AIR_LEVEL, MOUNT_HEALTH("vehicle_health"), JUMP_BAR("jump_meter"), EXPERIENCE_BAR,
        ITEM_NAME("selected_item_name"), SLEEP_FADE("sleep_overlay"), POTION_ICONS("effects"),
        DEBUG_TEXT("debug_overlay"), FPS_GRAPH("debug_overlay"), RECORD_OVERLAY("overlay_message"), TITLE_TEXT("title"),
        SUBTITLES("subtitle_overlay"), SCOREBOARD("scoreboard_sidebar"), CHAT_PANEL("chat"), PLAYER_LIST("tab_list");
        private final ResourceLocation id;
        private final ResourceLocation current;
        Vanilla() { this(null); }
        Vanilla(String renamed) {
            id = ResourceLocation.withDefaultNamespace(name().toLowerCase(Locale.ROOT));
            current = renamed == null ? id : ResourceLocation.withDefaultNamespace(renamed);
        }
        public ResourceLocation id() { return id; }
        public Named type() { return findOverlay(id); }
    }
    private static final Map<ResourceLocation,Named> REGISTERED = new LinkedHashMap<>();
    private static final Map<ResourceLocation,ResourceLocation> ALIASES = new HashMap<>();
    private static final Map<ResourceLocation,ResourceLocation> PREVIOUS = new HashMap<>();
    static {
        for (var element : Vanilla.values()) {
            ALIASES.put(element.id,element.current);
            PREVIOUS.putIfAbsent(element.current,element.id);
        }
    }
    private static ResourceLocation translate(ResourceLocation id) { return ALIASES.getOrDefault(id,id); }
    private static ResourceLocation mod(String id) {
        return ResourceLocation.fromNamespaceAndPath(ModLoadingContext.get().getActiveNamespace(),id);
    }
    private record Clock(float time) implements DeltaTracker {
        public float getGameTimeDeltaTicks() { return Minecraft.getInstance().getTimer().getGameTimeDeltaTicks(); }
        public float getGameTimeDeltaPartialTick(boolean paused) { return time; }
        public float getRealtimeDeltaTicks() { return Minecraft.getInstance().getTimer().getRealtimeDeltaTicks(); }
    }
    private static Named legacy(ResourceLocation key,LayeredDraw.Layer layer) {
        return new Named(PREVIOUS.getOrDefault(key,key),(gui,graphics,delta,w,h) -> layer.render(graphics,new Clock(delta)));
    }
    private static LayeredDraw.Layer modern(Overlay layer) {
        return (graphics,tick) -> layer.render(Minecraft.getInstance().gui,graphics,tick.getGameTimeDeltaPartialTick(false),
                graphics.guiWidth(),graphics.guiHeight());
    }
    public static void capture(List<GuiLayerManager.NamedLayer> layers) {
        REGISTERED.clear();
        for (var entry : layers) REGISTERED.put(entry.name(),legacy(entry.name(),entry.layer()));
    }
    public static Named findOverlay(ResourceLocation key) { return REGISTERED.get(translate(key)); }
    public static ImmutableList<Named> getOverlays() { return ImmutableList.copyOf(REGISTERED.values()); }
    public static Named getOverlay(RenderGuiLayerEvent event) {
        var id = event.getName();
        var mapped = REGISTERED.get(id);
        if (mapped != null) return mapped;
        var saved = legacy(id,event.getLayer());
        REGISTERED.put(id,saved);
        return saved;
    }
    public static void registerBelowAll(RegisterGuiLayersEvent event,String name,Overlay layer) {
        event.registerBelowAll(mod(name),modern(layer));
    }
    public static void registerAboveAll(RegisterGuiLayersEvent event,String name,Overlay layer) {
        event.registerAboveAll(mod(name),modern(layer));
    }
    public static void registerBelow(RegisterGuiLayersEvent event,ResourceLocation ref,String name,Overlay layer) {
        event.registerBelow(translate(ref),mod(name),modern(layer));
    }
    public static void registerAbove(RegisterGuiLayersEvent event,ResourceLocation ref,String name,Overlay layer) {
        event.registerAbove(translate(ref),mod(name),modern(layer));
    }
    public static float getPartialTick(RenderHighlightEvent event) { return event.getDeltaTracker().getGameTimeDeltaPartialTick(false); }
    public static float getPartialTick(RenderLevelStageEvent event) { return event.getPartialTick().getGameTimeDeltaPartialTick(false); }
    public static float getPartialTick(Minecraft client) { return client.getTimer().getGameTimeDeltaPartialTick(false); }
    public static com.mojang.authlib.GameProfile getGameProfile(User user) {
        var client = Minecraft.getInstance();
        if (client != null && client.getUser() == user) return client.getGameProfile();
        return new com.mojang.authlib.GameProfile(user.getProfileId(),user.getName());
    }
    public static float getPartialTick(RenderGuiLayerEvent event) { return event.getPartialTick().getGameTimeDeltaPartialTick(false); }
    public static float getPartialTick(RenderGuiEvent event) { return event.getPartialTick().getGameTimeDeltaPartialTick(false); }
    public static float getPartialTick(CustomizeGuiOverlayEvent event) { return event.getPartialTick().getGameTimeDeltaPartialTick(false); }
    public static Window getWindow(RenderGuiLayerEvent event) { return Minecraft.getInstance().getWindow(); }
    public static Window getWindow(RenderGuiEvent event) { return Minecraft.getInstance().getWindow(); }
    public static ArrayList<String> getLeft(CustomizeGuiOverlayEvent.DebugText event) { return (ArrayList<String>)event.getLeft(); }
    public static ArrayList<String> getRight(CustomizeGuiOverlayEvent.DebugText event) { return (ArrayList<String>)event.getRight(); }
    public static Minecraft getMinecraft(Gui target) { return Minecraft.getInstance(); }
    public static boolean shouldDrawSurvivalElements(Gui target) {
        var mc = getMinecraft(target);
        return mc.gameMode != null && mc.gameMode.canHurtPlayer() && mc.getCameraEntity() instanceof Player;
    }
    public static boolean debug(Options options) { return Minecraft.getInstance().gui.getDebugOverlay().showDebugScreen(); }
    public static void debug(Options options,boolean on) {
        if (debug(options)!=on) Minecraft.getInstance().gui.getDebugOverlay().toggleOverlay();
    }
    public static void setupOverlayRenderState(Gui target,boolean blend,boolean depth) {
        if (blend) { RenderSystem.enableBlend(); RenderSystem.defaultBlendFunc(); }
        else RenderSystem.disableBlend();
        if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
    }
}
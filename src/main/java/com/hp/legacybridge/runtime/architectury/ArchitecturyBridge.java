package com.hp.legacybridge.runtime.architectury;

import com.hp.legacybridge.runtime.LegacyTables;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.client.*;
import dev.architectury.event.events.common.*;
import dev.architectury.networking.NetworkManager;
import dev.architectury.networking.simple.*;
import dev.architectury.platform.hooks.EventBusesHooks;
import dev.architectury.extensions.injected.InjectedItemPropertiesExtension;
import dev.architectury.registry.registries.DeferredSupplier;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.storage.loot.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** 原生注册器直接读取模组容器。旧包之间仍可显式公布总线和订阅注册完成通知。 */
public final class ArchitecturyBridge {
    private ArchitecturyBridge() {}
    private static final Map<String, IEventBus> registered = new HashMap<>();
    private static final Map<String, List<Consumer<IEventBus>>> pending = new HashMap<>();

    public static void registerModEventBus(String id, IEventBus bus) {
        Objects.requireNonNull(bus);
        List<Consumer<IEventBus>> listeners;
        synchronized (registered) {
            if (registered.putIfAbsent(id, bus) != null) throw new IllegalStateException("Duplicate mod event bus: " + id);
            listeners = pending.remove(id);
        }
        if (listeners != null) listeners.forEach(listener -> listener.accept(bus));
    }

    public static void onRegistered(String id, Consumer<IEventBus> listener) {
        IEventBus bus;
        synchronized (registered) {
            bus = registered.get(id);
            if (bus == null) {
                pending.computeIfAbsent(id, key -> new ArrayList<>()).add(listener);
                return;
            }
        }
        listener.accept(bus);
    }

    public static Optional<IEventBus> getModEventBus(String id) {
        synchronized (registered) {
            if (registered.containsKey(id)) return Optional.of(registered.get(id));
        }
        return EventBusesHooks.getModEventBus(id);
    }

    private static InjectedItemPropertiesExtension extension(Item.Properties properties) {
        return (InjectedItemPropertiesExtension) (Object) properties;
    }
    public static Item.Properties arch$tab(Item.Properties properties, DeferredSupplier<CreativeModeTab> tab) {
        return extension(properties).arch$tab(tab);
    }
    public static Item.Properties arch$tab(Item.Properties properties, ResourceKey<CreativeModeTab> tab) {
        return extension(properties).arch$tab(tab);
    }
    public static Item.Properties arch$tab(Item.Properties properties, CreativeModeTab tab) {
        return extension(properties).arch$tab(tab);
    }

    public static void addPool(LootEvent.LootTableModificationContext context, LootPool pool) {
        context.addPool(new LootPool.Builder() {
            @Override public LootPool build() { return pool; }
        });
    }

    // 保留旧回调的抽象方法，使用默认方法承接新版事件，避免捕获变量和方法引用被重新排序。
    @FunctionalInterface
    public interface Loot extends LootEvent.ModifyLootTable {
        void modifyLootTable(LegacyTables.Data data, ResourceLocation id, LootEvent.LootTableModificationContext context, boolean builtin);
        @Override default void modifyLootTable(ResourceKey<LootTable> key, LootEvent.LootTableModificationContext context, boolean builtin) {
            var server = ServerLifecycleHooks.getCurrentServer();
            modifyLootTable(server == null ? null : LegacyTables.getLootData(server), key.location(), context, builtin);
        }
    }
    @FunctionalInterface
    public interface Respawn extends PlayerEvent.PlayerRespawn {
        void respawn(ServerPlayer player, boolean end);
        @Override default void respawn(ServerPlayer player, boolean end, Entity.RemovalReason reason) { respawn(player, end); }
    }
    @FunctionalInterface
    public interface Receiver extends NetworkManager.NetworkReceiver<RegistryFriendlyByteBuf> {
        void receive(FriendlyByteBuf buf, NetworkManager.PacketContext context);
        @Override default void receive(RegistryFriendlyByteBuf buf, NetworkManager.PacketContext context) {
            receive((FriendlyByteBuf) buf, context);
        }
    }
    @FunctionalInterface
    public interface Decoder<T extends Message> extends MessageDecoder<T> {
        T decode(FriendlyByteBuf buf);
        @Override default T decode(RegistryFriendlyByteBuf buf) { return decode((FriendlyByteBuf) buf); }
    }
    @FunctionalInterface
    public interface Hud extends ClientGuiEvent.RenderHud {
        void renderHud(GuiGraphics graphics, float partial);
        @Override default void renderHud(GuiGraphics graphics, DeltaTracker delta) {
            renderHud(graphics, delta.getGameTimeDeltaPartialTick(false));
        }
    }
    @FunctionalInterface
    public interface Before extends ClientGuiEvent.ScreenRenderPre {
        EventResult render(Screen screen, GuiGraphics graphics, int x, int y, float partial);
        @Override default EventResult render(Screen screen, GuiGraphics graphics, int x, int y, DeltaTracker delta) {
            return render(screen, graphics, x, y, delta.getGameTimeDeltaPartialTick(false));
        }
    }
    @FunctionalInterface
    public interface After extends ClientGuiEvent.ScreenRenderPost {
        void render(Screen screen, GuiGraphics graphics, int x, int y, float partial);
        @Override default void render(Screen screen, GuiGraphics graphics, int x, int y, DeltaTracker delta) {
            render(screen, graphics, x, y, delta.getGameTimeDeltaPartialTick(false));
        }
    }
    @FunctionalInterface
    public interface Scroll extends ClientRawInputEvent.MouseScrolled {
        EventResult mouseScrolled(Minecraft game, double amount);
        @Override default EventResult mouseScrolled(Minecraft game, double x, double y) { return mouseScrolled(game, y); }
    }
    @FunctionalInterface
    public interface ScreenScroll extends ClientScreenInputEvent.MouseScrolled {
        EventResult mouseScrolled(Minecraft game, Screen screen, double x, double y, double amount);
        @Override default EventResult mouseScrolled(Minecraft game, Screen screen, double x, double y, double horizontal, double vertical) {
            return mouseScrolled(game, screen, x, y, vertical);
        }
    }
    @FunctionalInterface
    public interface Tooltip extends ClientTooltipEvent.Item {
        void append(ItemStack stack, List<Component> lines, TooltipFlag flag);
        @Override default void append(ItemStack stack, List<Component> lines, Item.TooltipContext ctx, TooltipFlag flag) {
            append(stack, lines, flag);
        }
    }
}

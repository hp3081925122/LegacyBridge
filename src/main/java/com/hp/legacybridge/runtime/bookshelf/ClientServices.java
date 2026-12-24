package com.hp.legacybridge.runtime.bookshelf;

import com.hp.legacybridge.runtime.Loading;
import java.lang.reflect.Field;
import java.util.*;
import net.minecraft.advancements.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

public final class ClientServices {
    private ClientServices() {}
    public interface IClientHelper { Set<AdvancementHolder> getCompletedAdvancements(LocalPlayer player); }
    public static final IClientHelper CLIENT = player -> Progress.completed(player.connection.getAdvancements());

    static void bindLayers(Iterable<Block> blocks) {
        Loading.get().getModEventBus().addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() -> {
            for (Block block : blocks) if (block instanceof BindRenderLayer layer)
                ItemBlockRenderTypes.setRenderLayer(block, layer.getRenderLayerToBind());
        }));
    }

    static void register(Iterable<PreparableReloadListener> listeners) {
        Loading.get().getModEventBus().addListener(RegisterClientReloadListenersEvent.class,
                event -> listeners.forEach(event::registerReloadListener));
    }

    // 仅在客户端首次查询时解析进度字段，不占用界面正在使用的进度监听器。
    private static final class Progress {
        private static final Field FIELD;
        static {
            try {
                FIELD = ClientAdvancements.class.getDeclaredField("progress");
                FIELD.setAccessible(true);
            } catch (ReflectiveOperationException ex) { throw new ExceptionInInitializerError(ex); }
        }
        static Set<AdvancementHolder> completed(ClientAdvancements manager) {
            try {
                var result = new HashSet<AdvancementHolder>();
                ((Map<?,?>) FIELD.get(manager)).forEach((key, value) -> {
                    if (((AdvancementProgress) value).isDone()) result.add((AdvancementHolder) key);
                });
                return result;
            } catch (IllegalAccessException ex) { throw new IllegalStateException(ex); }
        }
    }

    public static int renderLinesReversed(GuiGraphics graphics, int x, int y, FormattedText text, int width) {
        var font = Minecraft.getInstance().font;
        var lines = font.split(text, width);
        int step = font.lineHeight + 1;
        for (int i = 0; i < lines.size(); i++)
            graphics.drawString(font, lines.get(i), x, y - (lines.size() - i) * step, 0xffffff);
        return lines.size() * step;
    }
}

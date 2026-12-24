package com.hp.legacybridge.runtime.puzzles;

import fuzs.puzzleslib.api.client.core.v1.ClientModConstructor;
import fuzs.puzzleslib.api.client.event.v1.entity.player.InteractionInputEvents;
import fuzs.puzzleslib.api.client.event.v1.gui.ItemTooltipCallback;
import fuzs.puzzleslib.api.core.v1.ContentRegistrationFlags;
import fuzs.puzzleslib.api.core.v1.Proxy;
import fuzs.puzzleslib.api.event.v1.core.*;
import fuzs.puzzleslib.api.resources.v1.*;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.*;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.repository.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;

public final class PuzzlesClient {
    private PuzzlesClient() {}

    public interface Attack {
        EventResult onAttackInteraction(Minecraft game, LocalPlayer player);
    }

    public static final EventInvoker<Attack> ATTACK = (phase, listener) ->
            InteractionInputEvents.ATTACK.register(phase, (game, player, hit) -> listener.onAttackInteraction(game,player));

    public interface Tooltip {
        EventInvoker<Tooltip> EVENT = (phase, listener) -> ItemTooltipCallback.EVENT.register(phase,
                (stack, lines, context, player, flags) -> listener.onItemTooltip(stack,player,lines,flags));
        void onItemTooltip(ItemStack stack, Player player, List<Component> lines, TooltipFlag flags);
    }

    public static void construct(String id, Supplier<ClientModConstructor> factory, ContentRegistrationFlags[] flags) {
        var mod = PuzzlesHooks.withFlags(ClientModConstructor.class, factory.get(), flags);
        var pairing = mod.getPairingIdentifier();
        if (pairing == null) ClientModConstructor.construct(id, () -> mod);
        else ClientModConstructor.construct(pairing, () -> mod);
    }

    public static Component getKeyMappingComponent(Proxy proxy, String name) {
        return KeyMapping.createNameSupplier(name).get();
    }

    public static RepositorySource buildClientPack(Supplier<AbstractModPackResources> factory, String modId,
            Component title, Component description, boolean required, boolean fixed) {
        return PackResourcesHelper.buildClientPack(ResourceLocation.fromNamespaceAndPath(modId,"main"),
                factory,title,description,required,Pack.Position.TOP,fixed,false);
    }
}

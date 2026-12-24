package com.hp.legacybridge.runtime.net;

import java.util.Optional;
import java.util.function.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.network.IContainerFactory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

public final class Buffers {
    private Buffers() {}
    public static RegistryAccess access() {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) return server.registryAccess();
        return FMLEnvironment.dist.isClient() ? ClientRegistries.access() : RegistryAccess.EMPTY;
    }
    private static final class ClientRegistries {
        static RegistryAccess access() {
            var game = net.minecraft.client.Minecraft.getInstance();
            var client = game == null ? null : game.getConnection();
            return client == null ? RegistryAccess.EMPTY : client.registryAccess();
        }
    }
    public static RegistryFriendlyByteBuf wrap(io.netty.buffer.ByteBuf buf) {
        return buf instanceof RegistryFriendlyByteBuf b ? b : new RegistryFriendlyByteBuf(buf, access(), ConnectionType.NEOFORGE);
    }
    /** 旧版 Balm 消息按原注册表编号读写，保留未知编号的空值语义。 */
    public static <T> void writeId(FriendlyByteBuf buf, IdMap<T> registry, T value) {
        int id = registry.getId(value);
        if (id == -1) throw new IllegalArgumentException("Unknown registry entry: " + value);
        buf.writeVarInt(id);
    }
    public static <T> T readById(FriendlyByteBuf buf, IdMap<T> registry) {
        return registry.byId(buf.readVarInt());
    }
    public static FriendlyByteBuf writeItem(FriendlyByteBuf buf, ItemStack stack) {
        ItemStack.OPTIONAL_STREAM_CODEC.encode(wrap(buf), stack);
        return buf;
    }
    public static ItemStack readItem(FriendlyByteBuf buf) { return ItemStack.OPTIONAL_STREAM_CODEC.decode(wrap(buf)); }
    public static FriendlyByteBuf writeComponent(FriendlyByteBuf buf, Component value) {
        ComponentSerialization.STREAM_CODEC.encode(wrap(buf), value);
        return buf;
    }
    public static Component readComponent(FriendlyByteBuf buf) { return ComponentSerialization.STREAM_CODEC.decode(wrap(buf)); }
    public static FriendlyByteBuf writeNbt(FriendlyByteBuf buf, CompoundTag tag) { return buf.writeNbt(tag); }
    public static void openScreen(ServerPlayer player, MenuProvider menu) { player.openMenu(menu); }
    public static void openScreen(ServerPlayer player, MenuProvider menu, BlockPos pos) { player.openMenu(menu, pos); }
    public static void openScreen(ServerPlayer player, MenuProvider menu, Consumer<FriendlyByteBuf> extra) {
        player.openMenu(menu, buf -> extra.accept(buf));
    }
    @FunctionalInterface
    public interface Factory<T extends AbstractContainerMenu> extends IContainerFactory<T> {
        T create(int id, Inventory inventory, FriendlyByteBuf data);
        @Override default T create(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
            return create(id,inventory,(FriendlyByteBuf)data);
        }
    }
    public static <T extends AbstractContainerMenu> MenuType<T> create(Factory<T> factory) {
        return IMenuTypeExtension.create(factory);
    }
    public static <T extends AbstractContainerMenu> T create(MenuType<T> type, int id, Inventory inventory, FriendlyByteBuf data) {
        return type.create(id,inventory,data == null ? null : wrap(data));
    }
    public static <T> T create(IMenuTypeExtension<T> type, int id, Inventory inventory, FriendlyByteBuf data) {
        return type.create(id,inventory,data == null ? null : wrap(data));
    }
    @FunctionalInterface
    public interface Reader<T> extends Function<FriendlyByteBuf,T>, StreamDecoder<FriendlyByteBuf,T> {
        @Override default T decode(FriendlyByteBuf buf) { return apply(buf); }
        default Reader<Optional<T>> asOptional() { return buf -> buf.readOptional(this); }
    }
    @FunctionalInterface
    public interface Writer<T> extends BiConsumer<FriendlyByteBuf,T>, StreamEncoder<FriendlyByteBuf,T> {
        @Override default void encode(FriendlyByteBuf buf, T value) { accept(buf, value); }
        default Writer<Optional<T>> asOptional() { return (buf, value) -> buf.writeOptional(value, this); }
    }
}
package com.hp.legacybridge.runtime;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.vehicle.MinecartSpawner;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import java.io.File;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.server.players.GameProfileCache;
import com.mojang.authlib.GameProfile;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.Optional;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.placement.*;
import net.minecraft.world.item.crafting.RecipeType;
import com.mojang.serialization.DataResult;

public final class MigrationApi {
    private MigrationApi() {}
    public static <T> MapCodec<T> mapCodec(Codec<T> codec) {
        return codec instanceof MapCodec.MapCodecCodec<T> map ? map.codec() : MapCodec.assumeMapUnsafe(codec);
    }
    public static int getBurnTime(ItemStack stack, RecipeType<?> recipe) { return stack.getBurnTime(recipe); }
    public static SpawnEggItem fromEntityType(EntityType<?> type) { return SpawnEggItem.byId(type); }
    public static void safeReplaceFile(File target, File incoming, File backup) {
        net.minecraft.Util.safeReplaceFile(target.toPath(),incoming.toPath(),backup.toPath());
    }
    public static <T,E extends Throwable> T getOrThrow(DataResult<T> result, Function<String,E> error) throws E {
        var problem = result.error();
        if (problem.isPresent()) throw error.apply(problem.get().message());
        return result.result().orElseThrow();
    }
    public static CompoundTag readAnySizeNbt(FriendlyByteBuf input) {
        return (CompoundTag)input.readNbt(NbtAccounter.unlimitedHeap());
    }
    public static void getAsync(GameProfileCache cache, String name, Consumer<Optional<GameProfile>> callback) {
        cache.getAsync(name).whenComplete((value,exception) -> callback.accept(value));
    }
    public static TextColor parseColor(String value) { return TextColor.parseColor(value).result().orElse(null); }
    public static double getMyRidingOffset(Entity rider) {
        var vehicle=rider.getVehicle();
        return -rider.getVehicleAttachmentPoint(vehicle==null ? rider : vehicle).y;
    }
    public static EntityDimensions dimensions(float width, float height, boolean fixed) {
        return fixed ? EntityDimensions.fixed(width,height) : EntityDimensions.scalable(width,height);
    }
    // 旧版检查只查询已生成的区块和生物群系可生成性，不再施加额外的频率筛选。
    private static final class Placement {
        static final StructurePlacement UNFILTERED = new RandomSpreadStructurePlacement(1,0,RandomSpreadType.LINEAR,0);
    }
    public static StructureCheckResult checkStructurePresence(StructureManager manager, ChunkPos chunk, Structure structure, boolean skipKnown) {
        return manager.checkStructurePresence(chunk,structure,Placement.UNFILTERED,skipKnown);
    }
    public interface NamedContainer { void legacybridge$name(Component name); }
    public static void setCustomName(BaseContainerBlockEntity target,Component value) { ((NamedContainer)target).legacybridge$name(value); }
    private static Style formatting(Style style) { return style.withHoverEvent(null).withClickEvent(null); }
    public static final Codec<Style> FORMATTING_CODEC = Style.Serializer.CODEC.xmap(MigrationApi::formatting,MigrationApi::formatting);
    public static File getServerDirectory(MinecraftServer server) { return server.getServerDirectory().toFile(); }
    public static ResourceLocation getDefaultLootTable(EntityType<?> type) { return type.getDefaultLootTable().location(); }
    public static BlockPos readBlockPos(CompoundTag tag) { return new BlockPos(tag.getInt("X"),tag.getInt("Y"),tag.getInt("Z")); }
    public static CompoundTag writeBlockPos(BlockPos pos) {
        CompoundTag out = new CompoundTag();
        out.putInt("X",pos.getX());
        out.putInt("Y",pos.getY());
        out.putInt("Z",pos.getZ());
        return out;
    }
    public static BaseSpawner getSpawner(FinalizeSpawnEvent event) {
        var owner = event.getSpawner();
        if (owner == null) return null;
        return owner.map(be -> be instanceof SpawnerBlockEntity source ? source.getSpawner() : null,
                e -> e instanceof MinecartSpawner source ? source.getSpawner() : null);
    }
    public static BlockEntity getSpawnerBlockEntity(BaseSpawner source) {
        var owner = source.getOwner();
        return owner == null ? null : owner.left().orElse(null);
    }
    public static Entity getSpawnerEntity(BaseSpawner source) {
        var owner = source.getOwner();
        return owner == null ? null : owner.right().orElse(null);
    }
    public static ItemStack getCloneItemStack(Block block,BlockGetter world,BlockPos pos,BlockState state) {
        if (world instanceof LevelReader level) return block.getCloneItemStack(level,pos,state);
        return new ItemStack(block);
    }
    public static CompoundTag getShareTag(Item item,ItemStack stack) { return Stacks.getTag(stack); }
    public static void readShareTag(Item item,ItemStack stack,CompoundTag tag) { Stacks.setTag(stack,tag); }
}
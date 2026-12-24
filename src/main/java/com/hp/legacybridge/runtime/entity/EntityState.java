package com.hp.legacybridge.runtime.entity;

import com.hp.legacybridge.mixin.PlacementAccessMixin;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

/** 仅在原版构建同步数据或收集追踪包的调用栈中保存参数，构造失败也恢复外层实体。 */
public final class EntityState {
    private EntityState() {}
    private static final ThreadLocal<SynchedEntityData.Builder> DEFINING = new ThreadLocal<>();
    private static final ThreadLocal<ServerEntity> TRACKING = new ThreadLocal<>();
    public static SynchedEntityData.Builder enter(SynchedEntityData.Builder builder) {
        var previous = DEFINING.get();
        DEFINING.set(builder);
        return previous;
    }
    public static void leave(SynchedEntityData.Builder previous) {
        if (previous == null) DEFINING.remove(); else DEFINING.set(previous);
    }
    public static SynchedEntityData.Builder builder() {
        return Objects.requireNonNull(DEFINING.get(),"Entity data can only be defined during entity construction");
    }
    public static <T> void define(SynchedEntityData receiver, EntityDataAccessor<T> key,T value) {
        if (receiver != null) throw new IllegalStateException("Synchronized entity data was already built");
        builder().define(key,value);
    }

    public static ServerEntity enter(ServerEntity tracker) {
        var previous = TRACKING.get();
        TRACKING.set(tracker);
        return previous;
    }
    public static void leave(ServerEntity previous) {
        if (previous == null) TRACKING.remove(); else TRACKING.set(previous);
    }
    public static ServerEntity tracker() {
        return Objects.requireNonNull(TRACKING.get(),"An entity tracker is required for the native spawn packet");
    }
    public static Packet<ClientGamePacketListener> getEntitySpawningPacket(Entity entity) {
        return new ClientboundAddEntityPacket(entity.getId(),entity.getUUID(),entity.getX(),entity.getY(),entity.getZ(),
                entity.getXRot(),entity.getYRot(),entity.getType(),SpawnFactories.LEGACY_PACKET,entity.getDeltaMovement(),entity.getYHeadRot());
    }
    public static ClientboundAddEntityPacket packet(Entity entity) { return packet(entity,0); }
    public static ClientboundAddEntityPacket packet(Entity entity,int data) {
        var tracker = TRACKING.get();
        if (tracker != null) return new ClientboundAddEntityPacket(entity,tracker,data);
        return new ClientboundAddEntityPacket(entity.getId(),entity.getUUID(),entity.getX(),entity.getY(),entity.getZ(),
                entity.getXRot(),entity.getYRot(),entity.getType(),data,entity.getDeltaMovement(),entity.getYHeadRot());
    }
    public interface Additional extends IEntityWithComplexSpawn {
        void writeSpawnData(FriendlyByteBuf data);
        void readSpawnData(FriendlyByteBuf data);
        @Override default void writeSpawnData(RegistryFriendlyByteBuf data) { writeSpawnData((FriendlyByteBuf)data); }
        @Override default void readSpawnData(RegistryFriendlyByteBuf data) {
            SpawnFactories.align((Entity)this,data);
            readSpawnData((FriendlyByteBuf)data);
        }
    }

    public static <T extends Mob> void register(EntityType<T> entity, SpawnPlacementType placement, Heightmap.Types height,
                                             SpawnPlacements.SpawnPredicate<T> test) {
        PlacementAccessMixin.legacybridge$register(entity,placement,height,test);
    }
    private static final class Placements {
        static final List<SpawnPlacementType> TYPES = List.of(SpawnPlacementTypes.ON_GROUND,SpawnPlacementTypes.IN_WATER,
                SpawnPlacementTypes.NO_RESTRICTIONS,SpawnPlacementTypes.IN_LAVA);
        static final List<String> NAMES = List.of("ON_GROUND","IN_WATER","NO_RESTRICTIONS","IN_LAVA");
    }
    public static boolean canSpawnAt(SpawnPlacementType type,LevelReader level,BlockPos pos,EntityType<?> entity) {
        return type.isSpawnPositionOk(level,pos,entity);
    }
    public static SpawnPlacementType[] values() { return Placements.TYPES.toArray(SpawnPlacementType[]::new); }
    public static int ordinal(SpawnPlacementType type) {
        int index = Placements.TYPES.indexOf(type);
        if (index < 0) throw new IllegalArgumentException("Unknown legacy spawn placement: " + type);
        return index;
    }
    public static String name(SpawnPlacementType type) { return Placements.NAMES.get(ordinal(type)); }
    public static SpawnPlacementType valueOf(String name) {
        int index = Placements.NAMES.indexOf(name);
        if (index < 0) throw new IllegalArgumentException("Unknown legacy spawn placement: " + name);
        return Placements.TYPES.get(index);
    }
}
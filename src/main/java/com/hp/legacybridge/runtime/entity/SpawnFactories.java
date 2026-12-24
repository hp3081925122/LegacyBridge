package com.hp.legacybridge.runtime.entity;

import com.google.common.collect.MapMaker;
import io.netty.buffer.Unpooled;
import java.util.*;
import java.util.function.BiFunction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.*;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.payload.AdvancedAddEntityPayload;

/** 旧 Forge 把自定义工厂和额外数据读取放在同一条消息内。仅在收到旧发送接口产生的包时恢复这一顺序。 */
public final class SpawnFactories {
    private SpawnFactories() {}
    public static final int LEGACY_PACKET=0xcb120101;
    private static final Map<EntityType.Builder<?>,BiFunction<Message,Level,? extends Entity>> BUILDERS=new MapMaker().weakKeys().makeMap();
    private static final Map<EntityType<?>,BiFunction<Message,Level,? extends Entity>> FACTORIES=new MapMaker().weakKeys().makeMap();
    private static final Map<Entity,Integer> OFFSETS=new MapMaker().weakKeys().makeMap();
    public static <T extends Entity> EntityType.Builder<T> setCustomClientFactory(EntityType.Builder<T> builder,BiFunction<Message,Level,T> factory) {
        if (factory==null) BUILDERS.remove(builder); else BUILDERS.put(builder,factory);
        return builder;
    }
    public static void finish(EntityType.Builder<?> builder,EntityType<?> type) {
        var factory=BUILDERS.get(builder);
        if (factory!=null) FACTORIES.put(type,factory);
    }
    public static Entity customClientSpawn(EntityType<?> type,Message message,Level level) {
        var factory=FACTORIES.get(type);
        return factory==null ? type.create(level) : factory.apply(message,level);
    }
    private static byte[] extra(ClientboundBundlePacket bundle,int id) {
        if (bundle!=null) {
            for (var item:bundle.subPackets())
                if (item instanceof ClientboundCustomPayloadPacket message
                        && message.payload() instanceof AdvancedAddEntityPayload extra && extra.entityId()==id)
                    return extra.customPayload();
        }
        return new byte[0];
    }
    public static Entity create(ClientboundAddEntityPacket packet,ClientboundBundlePacket bundle,Level level) {
        if (!FACTORIES.containsKey(packet.getType())) return packet.getType().create(level);
        byte[] bytes=extra(bundle,packet.getId());
        var buf=new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes),level.registryAccess(),ConnectionType.NEOFORGE);
        try {
            var entity=customClientSpawn(packet.getType(),new Message(packet,buf),level);
            if (entity instanceof EntityState.Additional && buf.readerIndex()>0) OFFSETS.put(entity,buf.readerIndex());
            return entity;
        } finally {
            buf.release();
        }
    }
    static void align(Entity entity,RegistryFriendlyByteBuf data) {
        var consumed=OFFSETS.remove(entity);
        if (consumed!=null) data.skipBytes(consumed);
    }
    public static final class Message {
        private final ClientboundAddEntityPacket packet;
        private final FriendlyByteBuf data;
        Message(ClientboundAddEntityPacket packet,FriendlyByteBuf data) { this.packet=packet; this.data=data; }
        // 接收端消息只有实体描述，旧工厂执行时实体尚未构造。
        public Entity getEntity() { return null; }
        public int getTypeId() { return BuiltInRegistries.ENTITY_TYPE.getId(packet.getType()); }
        public int getEntityId() { return packet.getId(); }
        public UUID getUuid() { return packet.getUUID(); }
        public double getPosX() { return packet.getX(); }
        public double getPosY() { return packet.getY(); }
        public double getPosZ() { return packet.getZ(); }
        public byte getPitch() { return rotation(packet.getXRot()); }
        public byte getYaw() { return rotation(packet.getYRot()); }
        public byte getHeadYaw() { return rotation(packet.getYHeadRot()); }
        private static byte rotation(float degrees) { return (byte)Math.round(degrees*256f/360f); }
        public int getVelX() { return (int)Math.round(packet.getXa()*8000); }
        public int getVelY() { return (int)Math.round(packet.getYa()*8000); }
        public int getVelZ() { return (int)Math.round(packet.getZa()*8000); }
        public FriendlyByteBuf getAdditionalData() { return data; }
    }
}
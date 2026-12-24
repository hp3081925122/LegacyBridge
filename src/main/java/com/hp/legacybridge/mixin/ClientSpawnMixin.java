package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.entity.SpawnFactories;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value=ClientPacketListener.class,remap=false)
abstract class ClientSpawnMixin {
    @Unique private ClientboundBundlePacket legacybridge$bundle;
    @Shadow public abstract ClientLevel getLevel();

    @WrapMethod(method="handleBundlePacket")
    private void legacybridge$bundle(ClientboundBundlePacket bundle,Operation<Void> original) {
        if (!Minecraft.getInstance().isSameThread()) {
            original.call(bundle);
            return;
        }
        var previous=legacybridge$bundle;
        legacybridge$bundle=bundle;
        try { original.call(bundle); }
        finally { legacybridge$bundle=previous; }
    }

    @Inject(method="handleAddEntity",at=@At(value="INVOKE",target="Lnet/minecraft/client/multiplayer/ClientPacketListener;createEntityFromPacket(Lnet/minecraft/network/protocol/game/ClientboundAddEntityPacket;)Lnet/minecraft/world/entity/Entity;"),cancellable=true)
    private void legacybridge$spawn(ClientboundAddEntityPacket packet,CallbackInfo callback) {
        if (packet.getData()!=SpawnFactories.LEGACY_PACKET) return;
        var level=getLevel();
        var entity=SpawnFactories.create(packet,legacybridge$bundle,level);
        callback.cancel();
        if (entity==null) return;
        entity.syncPacketPositionCodec(packet.getX(),packet.getY(),packet.getZ());
        entity.absMoveTo(packet.getX(),packet.getY(),packet.getZ(),packet.getYRot(),packet.getXRot());
        entity.setYHeadRot(packet.getYHeadRot());
        entity.setYBodyRot(packet.getYHeadRot());
        entity.setId(packet.getId());
        entity.setUUID(packet.getUUID());
        level.addEntity(entity);
        entity.lerpMotion(packet.getXa(),packet.getYa(),packet.getZa());
    }
}
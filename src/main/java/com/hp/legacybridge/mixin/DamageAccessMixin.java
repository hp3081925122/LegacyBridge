package com.hp.legacybridge.mixin;

import com.hp.legacybridge.runtime.event.Combat;
import java.util.Stack;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import org.spongepowered.asm.mixin.*;

@Mixin(value=LivingEntity.class, remap=false)
abstract class DamageAccessMixin implements Combat.Access {
    @Shadow protected Stack<DamageContainer> damageContainers;
    @Override public DamageContainer legacybridge$currentDamage() { return damageContainers.peek(); }
}
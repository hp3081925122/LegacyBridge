package com.hp.legacybridge.runtime.event;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/** 攻击、护甲前、吸收后三个阶段各自独立，取消后不重复触发下一阶段。 */
public final class Combat {
    private Combat() {}
    public interface Access { DamageContainer legacybridge$currentDamage(); }
    public static final class Tick extends LivingEvent implements ICancellableEvent {
        public Tick(LivingEntity target) { super(target); }
    }
    public abstract static class Base extends LivingEvent implements ICancellableEvent {
        private final DamageSource source;
        protected float amount;
        protected Base(LivingEntity target, DamageSource source, float amount) {
            super(target);
            this.source = source;
            this.amount = amount;
        }
        public DamageSource getSource() { return source; }
        public float getAmount() { return amount; }
    }
    public static final class Attack extends Base {
        public Attack(LivingEntity target, DamageSource source, float amount) { super(target,source,amount); }
    }
    public static final class Hurt extends Base {
        public Hurt(LivingEntity target, DamageSource source, float amount) { super(target,source,amount); }
        public void setAmount(float value) { amount = value; }
    }
    public static final class Damage extends Base {
        public Damage(LivingEntity target, DamageSource source, float amount) { super(target,source,amount); }
        public void setAmount(float value) { amount = value; }
    }
    public static boolean tick(LivingEntity mob) { return NeoForge.EVENT_BUS.post(new Tick(mob)).isCanceled(); }
    public static boolean attack(LivingEntity mob,DamageSource source,float amount) {
        return NeoForge.EVENT_BUS.post(new Attack(mob,source,amount)).isCanceled();
    }
    public static boolean beforeArmor(LivingEntity mob,DamageSource source) {
        DamageContainer current = ((Access)mob).legacybridge$currentDamage();
        var event = NeoForge.EVENT_BUS.post(new Hurt(mob,source,current.getNewDamage()));
        float amount = event.isCanceled() ? 0 : event.getAmount();
        current.setNewDamage(amount);
        return amount <= 0;
    }
    public static void afterAbsorption(LivingEntity mob,DamageSource source) {
        DamageContainer current = ((Access)mob).legacybridge$currentDamage();
        var event = NeoForge.EVENT_BUS.post(new Damage(mob,source,current.getNewDamage()));
        current.setNewDamage(event.isCanceled() ? 0 : event.getAmount());
    }
}
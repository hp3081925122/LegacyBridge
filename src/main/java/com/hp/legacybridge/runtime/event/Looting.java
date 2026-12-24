package com.hp.legacybridge.runtime.event;

import com.hp.legacybridge.runtime.EnchantmentsCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.enchanting.EnchantedEntityLootEvent;

/** 死亡掉落的自定义钩子与掉落事件共用本次计算；战利品条件的单独查询仍分别发事件。 */
public final class Looting {
    private Looting() {}
    public static class LevelEvent extends LivingEvent {
        private final DamageSource source;
        private int level;
        public LevelEvent(LivingEntity target,DamageSource source,int level) {
            super(target);
            this.source=source;
            this.level=level;
        }
        public DamageSource getDamageSource() { return source; }
        public int getLootingLevel() { return level; }
        public void setLootingLevel(int value) { level=value; }
    }
    private record Drop(LivingEntity target,DamageSource source,int level) {}
    private static final ThreadLocal<Drop> CURRENT=new ThreadLocal<>();
    public static void bind() {
        NeoForge.EVENT_BUS.addListener(EnchantedEntityLootEvent.class,event -> {
            if (event.getEnchantment().is(Enchantments.LOOTING)) {
                int level=getLootingLevel(event.getEntity(),event.getDamageSource(),event.getEnchantmentLevel());
                event.setEnchantmentLevel(level);
            }
        });
    }
    public static void during(LivingEntity target,DamageSource source,Runnable action) {
        var before=CURRENT.get();
        var current=new Drop(target,source,getLootingLevel(target,source.getEntity(),source));
        CURRENT.set(current);
        try { action.run(); }
        finally { if (before==null) CURRENT.remove(); else CURRENT.set(before); }
    }
    public static int forDrop(LivingEntity target,DamageSource source) {
        var frame=CURRENT.get();
        return frame!=null && frame.target()==target && frame.source()==source
                ? frame.level() : getLootingLevel(target,source.getEntity(),source);
    }
    public static ServerLevel server(LivingEntity entity) { return (ServerLevel)entity.level(); }
    public static int getLootingLevel(LivingDropsEvent event) { return forDrop(event.getEntity(),event.getSource()); }
    public static int getLootingLevel(Entity target,Entity killer,DamageSource source) {
        int level=killer instanceof LivingEntity living ? EnchantmentsCompat.getMobLooting(living) : 0;
        return target instanceof LivingEntity living ? getLootingLevel(living,source,level) : level;
    }
    public static int getLootingLevel(LivingEntity target,DamageSource source,int amount) {
        return NeoForge.EVENT_BUS.post(new LevelEvent(target,source,amount)).getLootingLevel();
    }
    public static int getLootingModifier(LootContext context) {
        return getLootingLevel(context.getParamOrNull(LootContextParams.THIS_ENTITY),
                context.getParamOrNull(LootContextParams.ATTACKING_ENTITY),context.getParamOrNull(LootContextParams.DAMAGE_SOURCE));
    }
}
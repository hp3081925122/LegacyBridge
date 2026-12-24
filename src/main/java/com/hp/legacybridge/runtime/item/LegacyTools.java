package com.hp.legacybridge.runtime.item;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Block;

/** 只替换旧版的构造点和继承入口，仍是原生工具子类。保留可由模组重写的基础属性。 */
public final class LegacyTools {
    private LegacyTools() {}
    public interface Tool { float getAttackDamage(); }
    private record Stats(float damage,ItemAttributeModifiers modifiers) {}
    public static class Sword extends SwordItem implements Tool {
        private final Stats values;
        public Sword(Tier tier,int damage,float speed,Properties props) {
            super(tier,props);
            values = new Stats(damage + tier.getAttackDamageBonus(),SwordItem.createAttributes(tier,damage,speed));
        }
        @Override public float getAttackDamage() { return values.damage; }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return values.modifiers; }
    }
    public static class Pick extends PickaxeItem implements Tool {
        private final Stats values;
        public Pick(Tier tier,int damage,float speed,Properties props) {
            super(tier,props);
            values = new Stats(damage + tier.getAttackDamageBonus(),DiggerItem.createAttributes(tier,damage,speed));
        }
        @Override public float getAttackDamage() { return values.damage; }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return values.modifiers; }
    }
    public static class Axe extends AxeItem implements Tool {
        private final Stats values;
        public Axe(Tier tier,float damage,float speed,Properties props) {
            super(tier,props);
            values = new Stats(damage + tier.getAttackDamageBonus(),DiggerItem.createAttributes(tier,damage,speed));
        }
        @Override public float getAttackDamage() { return values.damage; }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return values.modifiers; }
    }
    public static class Hoe extends HoeItem implements Tool {
        private final Stats values;
        public Hoe(Tier tier,int damage,float speed,Properties props) {
            super(tier,props);
            values = new Stats(damage + tier.getAttackDamageBonus(),DiggerItem.createAttributes(tier,damage,speed));
        }
        @Override public float getAttackDamage() { return values.damage; }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return values.modifiers; }
    }
    public static class Shovel extends ShovelItem implements Tool {
        private final Stats values;
        public Shovel(Tier tier,float damage,float speed,Properties props) {
            super(tier,props);
            values = new Stats(damage + tier.getAttackDamageBonus(),DiggerItem.createAttributes(tier,damage,speed));
        }
        @Override public float getAttackDamage() { return values.damage; }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return values.modifiers; }
    }
    public static class Digger extends DiggerItem implements Tool {
        private final Stats values;
        public Digger(float damage,float speed,Tier tier,TagKey<Block> tag,Properties props) {
            super(tier,tag,props);
            values = new Stats(damage + tier.getAttackDamageBonus(),DiggerItem.createAttributes(tier,damage,speed));
        }
        @Override public float getAttackDamage() { return values.damage; }
        @Override public ItemAttributeModifiers getDefaultAttributeModifiers() { return values.modifiers; }
    }
}
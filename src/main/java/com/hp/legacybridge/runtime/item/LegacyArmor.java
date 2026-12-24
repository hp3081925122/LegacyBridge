package com.hp.legacybridge.runtime.item;

import com.hp.legacybridge.runtime.References;
import java.util.*;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.crafting.Ingredient;

/** 旧材料接口保留每个部件独立的耐久、护甲值、修理材料和贴图名。 */
public final class LegacyArmor {
    private LegacyArmor() {}
    public interface Material {
        int getDurabilityForType(Type type);
        int getDefenseForType(Type type);
        int getEnchantmentValue();
        SoundEvent getEquipSound();
        Ingredient getRepairIngredient();
        String getName();
        float getToughness();
        float getKnockbackResistance();
    }
    public enum Builtin implements Material {
        LEATHER(ArmorMaterials.LEATHER,"leather",5), CHAIN(ArmorMaterials.CHAIN,"chainmail",15),
        IRON(ArmorMaterials.IRON,"iron",15), GOLD(ArmorMaterials.GOLD,"gold",7),
        DIAMOND(ArmorMaterials.DIAMOND,"diamond",33), TURTLE(ArmorMaterials.TURTLE,"turtle",25),
        NETHERITE(ArmorMaterials.NETHERITE,"netherite",37);
        final Holder<ArmorMaterial> holder;
        final String id;
        final int factor;
        Builtin(Holder<ArmorMaterial> holder,String id,int factor) { this.holder=holder; this.id=id; this.factor=factor; }
        @Override public int getDurabilityForType(Type type) { return type.getDurability(factor); }
        @Override public int getDefenseForType(Type type) { return holder.value().getDefense(type); }
        @Override public int getEnchantmentValue() { return holder.value().enchantmentValue(); }
        @Override public SoundEvent getEquipSound() { return holder.value().equipSound().value(); }
        @Override public Ingredient getRepairIngredient() { return holder.value().repairIngredient().get(); }
        @Override public String getName() { return id; }
        @Override public float getToughness() { return holder.value().toughness(); }
        @Override public float getKnockbackResistance() { return holder.value().knockbackResistance(); }
    }
    private static final Map<Material,Holder<ArmorMaterial>> CACHE = new IdentityHashMap<>();
    private static final Map<ArmorMaterial,Material> REVERSE = new IdentityHashMap<>();
    public static synchronized Holder<ArmorMaterial> wrap(Material legacy) {
        if (legacy instanceof Builtin builtin) return builtin.holder;
        Holder<ArmorMaterial> known = CACHE.get(legacy);
        if (known != null) return known;
        var values = new EnumMap<Type,Integer>(Type.class);
        for (Type part : List.of(Type.HELMET,Type.CHESTPLATE,Type.LEGGINGS,Type.BOOTS))
            values.put(part,legacy.getDefenseForType(part));
        var layer = new ArmorMaterial.Layer(ResourceLocation.parse(legacy.getName()));
        var material = new ArmorMaterial(values,legacy.getEnchantmentValue(),References.wrap(legacy.getEquipSound()),
                legacy::getRepairIngredient,List.of(layer),legacy.getToughness(),legacy.getKnockbackResistance());
        var result = Holder.direct(material);
        CACHE.put(legacy,result);
        REVERSE.put(material,legacy);
        return result;
    }
    public static synchronized Material unwrap(Holder<ArmorMaterial> holder) {
        for (Builtin builtin : Builtin.values()) if (builtin.holder.value()==holder.value()) return builtin;
        Material found = REVERSE.get(holder.value());
        if (found == null) throw new IllegalArgumentException("Native armor material has no legacy durability mapping: " + holder);
        return found;
    }
    public static Material getMaterial(ArmorItem armor) { return unwrap(armor.getMaterial()); }
    public static float knockback(ArmorItem armor) { return armor.getMaterial().value().knockbackResistance(); }
    public static class Worn extends ArmorItem {
        protected final Material material;
        protected final float knockbackResistance;
        public Worn(Material legacy,Type part,Properties properties) {
            super(wrap(legacy),part,Equipment.defaultDurability(properties,legacy.getDurabilityForType(part)));
            this.material = legacy;
            this.knockbackResistance = legacy.getKnockbackResistance();
        }
    }
    public interface Texture {
        String getArmorTexture(ItemStack stack,Entity owner,EquipmentSlot slot,String layer);
    }
    public static ResourceLocation texture(Texture armor,ItemStack stack,Entity owner,EquipmentSlot slot,
                                           ArmorMaterial.Layer layer,boolean inner) {
        String path = layer.texture(inner).getPath();
        String suffix = path.endsWith("_overlay.png") ? "overlay" : null;
        var result = armor.getArmorTexture(stack,owner,slot,suffix);
        return result == null ? null : ResourceLocation.parse(result);
    }
}
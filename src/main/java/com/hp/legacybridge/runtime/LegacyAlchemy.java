package com.hp.legacybridge.runtime;

import com.hp.legacybridge.mixin.CloudAccessMixin;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.neoforged.neoforge.common.*;

/** 旧药水 API 使用值和独立的效果列表，新版由一个不可变物品组件承载。 */
public final class LegacyAlchemy {
    private LegacyAlchemy() {}
    public static final Potion EMPTY=new Potion();
    private static final String CURE="legacybridge:item/";
    public static MobEffect addAttributeModifier(MobEffect effect,Attribute attribute,String uuid,double amount,AttributeModifier.Operation op) {
        return effect.addAttributeModifier(References.wrap(attribute),Modifiers.key(UUID.fromString(uuid)),amount,op);
    }
    public static void addAttributeModifiers(MobEffect effect,LivingEntity entity,AttributeMap attributes,int amplifier) {
        effect.addAttributeModifiers(attributes,amplifier);
    }
    public static void removeAttributeModifiers(MobEffect effect,LivingEntity entity,AttributeMap attributes,int amplifier) {
        effect.removeAttributeModifiers(attributes);
    }
    public static Component formatDuration(MobEffectInstance effect,float scale) {
        return MobEffectUtil.formatDuration(effect,scale,20.0F);
    }
    public static int getId(MobEffect effect) {
        int index=BuiltInRegistries.MOB_EFFECT.getId(effect);
        return index < 0 ? -1 : index+1;
    }
    public static int getIdFromNullable(MobEffect effect) { return effect==null ? -1 : getId(effect); }
    public static MobEffect byId(int id) { return id<1 ? null : BuiltInRegistries.MOB_EFFECT.byId(id-1); }

    public interface Treatment { List<ItemStack> getCurativeItems(); }
    private static EffectCure cure(ItemStack item) {
        if (item.is(Items.MILK_BUCKET)) return EffectCures.MILK;
        return EffectCure.get(CURE+BuiltInRegistries.ITEM.getKey(item.getItem()));
    }
    public static void customize(Treatment source,Set<EffectCure> cures) {
        cures.add(EffectCures.PROTECTED_BY_TOTEM);
        for (var item:source.getCurativeItems()) if (!item.isEmpty()) cures.add(cure(item));
    }
    public static List<ItemStack> defaultRemedies(MobEffect effect) { return new ArrayList<>(List.of(new ItemStack(Items.MILK_BUCKET))); }
    public static List<ItemStack> getCurativeItems(MobEffect effect) {
        return effect instanceof Treatment t ? t.getCurativeItems() : new ArrayList<>(List.of(new ItemStack(Items.MILK_BUCKET)));
    }
    public static void setCurativeItems(MobEffectInstance effect,List<ItemStack> items) {
        var cures=effect.getCures();
        cures.removeIf(c -> c==EffectCures.MILK || c.name().startsWith(CURE));
        for (var item:items) if (!item.isEmpty()) cures.add(cure(item));
    }
    public static List<ItemStack> getCurativeItems(MobEffectInstance effect) {
        var items=new ArrayList<ItemStack>();
        if (effect.getCures().contains(EffectCures.MILK)) items.add(new ItemStack(Items.MILK_BUCKET));
        for (var c:effect.getCures()) if (c.name().startsWith(CURE)) {
            var id=ResourceLocation.tryParse(c.name().substring(CURE.length()));
            if (id!=null && BuiltInRegistries.ITEM.containsKey(id)) items.add(new ItemStack(BuiltInRegistries.ITEM.get(id)));
        }
        return new AbstractList<>() {
            @Override public int size() { return items.size(); }
            @Override public ItemStack get(int i) { return items.get(i); }
            @Override public void add(int i, ItemStack s) { items.add(i,s); setCurativeItems(effect,items); }
            @Override public ItemStack set(int i, ItemStack s) {
                var old=items.set(i,s); setCurativeItems(effect,items); return old;
            }
            @Override public ItemStack remove(int i) {
                var old=items.remove(i); setCurativeItems(effect,items); return old;
            }
        };
    }
    public static boolean isCurativeItem(MobEffectInstance effect,ItemStack item) {
        return !item.isEmpty() && effect.getCures().contains(cure(item));
    }
    public static void addCurativeItem(MobEffectInstance effect,ItemStack item) {
        if (!item.isEmpty()) effect.getCures().add(cure(item));
    }
    public static boolean curePotionEffects(LivingEntity target,ItemStack item) {
        return !item.isEmpty() && !target.level().isClientSide() && target.removeEffectsCuredBy(cure(item));
    }

    private static PotionContents contents(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS,PotionContents.EMPTY);
    }
    private static Optional<Holder<Potion>> ref(Potion potion) {
        return potion==null || potion==EMPTY ? Optional.empty() : Optional.of(References.wrap(potion));
    }
    public static Potion byName(String text) {
        var id=ResourceLocation.tryParse(text);
        return id==null ? EMPTY : BuiltInRegistries.POTION.getOptional(id).orElse(EMPTY);
    }
    public static String getName(Potion potion,String prefix) { return Potion.getName(ref(potion),prefix); }
    public static Potion getPotion(ItemStack stack) { return contents(stack).potion().map(Holder::value).orElse(EMPTY); }
    public static Potion getPotion(CompoundTag tag) { return tag==null ? EMPTY : byName(tag.getString("Potion")); }
    public static ItemStack setPotion(ItemStack stack,Potion potion) {
        var old=contents(stack);
        stack.set(DataComponents.POTION_CONTENTS,new PotionContents(ref(potion),old.customColor(),old.customEffects()));
        return stack;
    }
    public static List<MobEffectInstance> getMobEffects(ItemStack stack) {
        return getAllEffects(getPotion(stack),getCustomEffects(stack));
    }
    public static List<MobEffectInstance> getAllEffects(Potion base,Collection<MobEffectInstance> custom) {
        var result=new ArrayList<>(base.getEffects());
        result.addAll(custom);
        return result;
    }
    public static List<MobEffectInstance> getAllEffects(CompoundTag tag) {
        return getAllEffects(getPotion(tag),getCustomEffects(tag));
    }
    public static List<MobEffectInstance> getCustomEffects(ItemStack stack) {
        return new ArrayList<>(contents(stack).customEffects());
    }
    public static List<MobEffectInstance> getCustomEffects(CompoundTag tag) {
        var out=new ArrayList<MobEffectInstance>();
        getCustomEffects(tag,out);
        return out;
    }
    public static void getCustomEffects(CompoundTag tag,List<MobEffectInstance> out) {
        if (tag==null) return;
        var list=tag.getList("CustomPotionEffects",Tag.TAG_COMPOUND);
        for (int i=0;i<list.size();i++) {
            var value=load(list.getCompound(i));
            if (value!=null) out.add(value);
        }
    }
    public static ItemStack setCustomEffects(ItemStack stack,Collection<MobEffectInstance> list) {
        if (list.isEmpty()) return stack;
        var old=contents(stack);
        var effects=new ArrayList<>(old.customEffects());
        effects.addAll(list);
        stack.set(DataComponents.POTION_CONTENTS,new PotionContents(old.potion(),old.customColor(),List.copyOf(effects)));
        return stack;
    }
    public static int getColor(ItemStack stack) {
        var data=contents(stack);
        return data.customColor().orElseGet(() -> data.potion().isEmpty() ? 16253176 : getColor(getMobEffects(stack)));
    }
    public static int getColor(Potion potion) { return potion==EMPTY ? 16253176 : getColor(potion.getEffects()); }
    public static int getColor(Collection<MobEffectInstance> effects) {
        // 旧调用约定只包含 RGB，效果权重为可见效果的等级。保留旧版本的浮点取整。
        if (effects.isEmpty()) return 3694022;
        int total=0;
        float[] rgb=new float[3];
        for (var effect:effects) {
            if (!effect.isVisible()) continue;
            int color=effect.getEffect().value().getColor();
            int weight=effect.getAmplifier()+1;
            total+=weight;
            for (int channel=0;channel<3;channel++)
                rgb[channel]+=((color >>> (8*channel))&255) / 255.0f * weight;
        }
        if (total==0) return 0;
        int result=0;
        for (int i=0;i<3;i++) result|=(int)(rgb[i]/total*255.0f) << (8*i);
        return result;
    }
    public static void addPotionTooltip(ItemStack stack,List<Component> text,float scale) {
        contents(stack).addPotionTooltip(text::add,scale,20.0F);
    }
    public static void addPotionTooltip(List<MobEffectInstance> effects,List<Component> text,float scale) {
        PotionContents.addPotionTooltip(effects,text::add,scale,20.0F);
    }
    public static Potion getPotion(AreaEffectCloud cloud) {
        return ((CloudAccessMixin)cloud).legacybridge$contents().potion().map(Holder::value).orElse(EMPTY);
    }
    public static void setPotion(AreaEffectCloud cloud,Potion potion) {
        var old=((CloudAccessMixin)cloud).legacybridge$contents();
        cloud.setPotionContents(new PotionContents(ref(potion),old.customColor(),old.customEffects()));
    }
    public static void setFixedColor(AreaEffectCloud cloud,int color) {
        var old=((CloudAccessMixin)cloud).legacybridge$contents();
        cloud.setPotionContents(new PotionContents(old.potion(),Optional.of(color),old.customEffects()));
    }
    public static int getColor(AreaEffectCloud cloud) {
        var old=((CloudAccessMixin)cloud).legacybridge$contents();
        return old.customColor().orElseGet(() -> old.hasEffects() ? getColor(getAllEffects(getPotion(cloud),old.customEffects())) : 0);
    }

    public static CompoundTag save(MobEffectInstance effect,CompoundTag tag) {
        var value=effect.getEffect().value();
        tag.putInt("Id",getId(value));
        var key=BuiltInRegistries.MOB_EFFECT.getKey(value);
        if (key!=null) tag.putString("forge:id",key.toString());
        tag.putByte("Amplifier",(byte)effect.getAmplifier());
        tag.putInt("Duration",effect.getDuration());
        tag.putBoolean("Ambient",effect.isAmbient());
        tag.putBoolean("ShowParticles",effect.isVisible());
        tag.putBoolean("ShowIcon",effect.showIcon());
        var hidden=((com.hp.legacybridge.mixin.EffectAccessMixin)effect).legacybridge$hidden();
        if (hidden!=null) tag.put("HiddenEffect",save(hidden,new CompoundTag()));
        ListTag remedies=new ListTag();
        for (var item:getCurativeItems(effect)) remedies.add(LegacyItems.serializeNBT(item));
        tag.put("CurativeItems",remedies);
        return tag;
    }
    public static MobEffectInstance load(CompoundTag data) { return read(data,null); }
    private static MobEffectInstance read(CompoundTag data,MobEffect parent) {
        if (data.contains("id",Tag.TAG_STRING)) return MobEffectInstance.load(data);
        var value=parent;
        if (value==null) {
            var name=ResourceLocation.tryParse(data.getString("forge:id"));
            if (name!=null) value=BuiltInRegistries.MOB_EFFECT.get(name);
            if (value==null) value=byId(data.getInt("Id"));
        }
        if (value==null) return null;
        var hidden=data.contains("HiddenEffect",Tag.TAG_COMPOUND) ? read(data.getCompound("HiddenEffect"),value) : null;
        boolean visible=!data.contains("ShowParticles") || data.getBoolean("ShowParticles");
        var effect=new MobEffectInstance(References.wrap(value),data.getInt("Duration"),Math.max(0,data.getByte("Amplifier")),
                data.getBoolean("Ambient"),visible,data.contains("ShowIcon") ? data.getBoolean("ShowIcon") : visible,hidden);
        if (data.contains("CurativeItems",Tag.TAG_LIST)) {
            var entries=data.getList("CurativeItems",Tag.TAG_COMPOUND);
            var items=new ArrayList<ItemStack>();
            for (int i=0;i<entries.size();i++) items.add(LegacyItems.of(entries.getCompound(i)));
            setCurativeItems(effect,items);
        }
        return effect;
    }
    static void project(PotionContents data,CompoundTag tag) {
        data.potion().flatMap(Holder::unwrapKey).ifPresent(id -> tag.putString("Potion",id.location().toString()));
        data.customColor().ifPresent(color -> tag.putInt("CustomPotionColor",color));
        if (!data.customEffects().isEmpty()) {
            var list=new ListTag();
            for (var effect:data.customEffects()) list.add(save(effect,new CompoundTag()));
            tag.put("CustomPotionEffects",list);
        }
    }
    static PotionContents parse(CompoundTag tag) {
        Optional<Integer> color=tag.contains("CustomPotionColor") ? Optional.of(tag.getInt("CustomPotionColor")) : Optional.empty();
        return new PotionContents(ref(getPotion(tag)),color,List.copyOf(getCustomEffects(tag)));
    }
}
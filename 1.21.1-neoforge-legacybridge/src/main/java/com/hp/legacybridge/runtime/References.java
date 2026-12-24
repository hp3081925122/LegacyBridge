package com.hp.legacybridge.runtime;

import com.google.common.collect.MapMaker;
import com.mojang.datafixers.util.Pair;
import java.util.*;
import java.util.stream.Collectors;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.food.Foods;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.level.gameevent.GameEvent;

/** 游戏对象在旧版作为值传递时，按当前注册表找到实际引用，兼容尚未登记的直接值。 */
public final class References {
    private References() {}
    public static Object value(Holder<?> holder) { return holder == null ? null : holder.value(); }
    public static Holder<MobEffect> wrap(MobEffect effect) { return effect == null ? null : BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect); }
    public static Holder<Attribute> wrap(Attribute attr) { return attr == null ? null : BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attr); }
    public static Holder<GameEvent> wrap(GameEvent event) { return event == null ? null : BuiltInRegistries.GAME_EVENT.wrapAsHolder(event); }
    public static Holder<SoundEvent> wrap(SoundEvent sound) { return sound == null ? null : BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound); }
    public static Holder<Potion> wrap(Potion potion) { return potion == null ? null : BuiltInRegistries.POTION.wrapAsHolder(potion); }

    private static final Map<FoodProperties.Builder,FoodFlags> BUILDERS = new MapMaker().weakKeys().makeMap();
    private static final Map<FoodProperties,FoodFlags> FOODS = new MapMaker().weakKeys().makeMap();
    private static final class FoodFlags {
        boolean meat;
        Float saturation;
        FoodFlags copy() {
            var flags = new FoodFlags();
            flags.meat = meat;
            flags.saturation = saturation;
            return flags;
        }
    }
    public static FoodProperties.Builder meat(FoodProperties.Builder builder) {
        BUILDERS.computeIfAbsent(builder,k -> new FoodFlags()).meat = true;
        return builder;
    }
    public static FoodProperties.Builder saturationModifier(FoodProperties.Builder builder, float modifier) {
        BUILDERS.computeIfAbsent(builder,k -> new FoodFlags()).saturation = modifier;
        return builder.saturationModifier(modifier);
    }
    public static FoodProperties build(FoodProperties.Builder builder) {
        var properties = builder.build();
        var flags = BUILDERS.get(builder);
        if (flags != null) FOODS.put(properties, flags.copy());
        return properties;
    }
    public static int getNutrition(FoodProperties food) { return food.nutrition(); }
    public static float getSaturationModifier(FoodProperties food) {
        FoodFlags flags = FOODS.get(food);
        if (flags != null && flags.saturation != null) return flags.saturation;
        return food.nutrition() == 0 ? 0 : food.saturation() / (food.nutrition() * 2F);
    }
    public static boolean isFastFood(FoodProperties food) { return food.eatDurationTicks() == 16; }
    public static boolean isMeat(FoodProperties food) {
        FoodFlags flags = FOODS.get(food);
        if (flags != null && flags.meat) return true;
        return Vanilla.meats.contains(food);
    }
    private static final class Vanilla {
        private static final Set<FoodProperties> meats = Collections.newSetFromMap(new IdentityHashMap<>());
        static {
            Collections.addAll(meats, Foods.BEEF, Foods.CHICKEN, Foods.COOKED_BEEF, Foods.COOKED_CHICKEN, Foods.COOKED_MUTTON, Foods.COOKED_PORKCHOP, Foods.COOKED_RABBIT, Foods.MUTTON, Foods.PORKCHOP, Foods.RABBIT, Foods.ROTTEN_FLESH);
        }
    }
    public static List<Pair<MobEffectInstance,Float>> getEffects(FoodProperties food) {
        return food.effects().stream().map(e -> Pair.of(e.effect(), e.probability())).collect(Collectors.toList());
    }
}
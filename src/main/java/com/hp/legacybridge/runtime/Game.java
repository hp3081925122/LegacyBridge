package com.hp.legacybridge.runtime;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.MapMaker;
import java.util.concurrent.ConcurrentMap;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;

public final class Game {
    private Game() {}
    private static final ConcurrentMap<StateHolder<?,?>,ImmutableMap<Property<?>, Comparable<?>>> STATES = new MapMaker().weakKeys().makeMap();
    // 旧版按属性相等性查找，新版改用对象身份。相等但来源不同的属性只在快速查找失败时匹配。
    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> Property<T> canonical(StateHolder<?,?> state, Property<T> key) {
        if (state.hasProperty(key)) return key;
        for (var actual : state.getProperties()) if (key.equals(actual)) return (Property<T>)actual;
        return key;
    }
    public static <T extends Comparable<T>> boolean hasProperty(StateHolder<?,?> state, Property<T> key) {
        if (state.hasProperty(key)) return true;
        for (var actual : state.getProperties()) if (key.equals(actual)) return true;
        return false;
    }
    public static <T extends Comparable<T>> T getValue(StateHolder<?,?> state, Property<T> key) {
        return state.getValue(canonical(state,key));
    }
    public static <T extends Comparable<T>> java.util.Optional<T> getOptionalValue(StateHolder<?,?> state, Property<T> key) {
        return state.getOptionalValue(canonical(state,key));
    }
    public static <T extends Comparable<T>, S> S setValue(StateHolder<?,S> state, Property<T> key, T value) {
        return state.setValue(canonical(state,key),value);
    }
    public static <T extends Comparable<T>, S> S trySetValue(StateHolder<?,S> state, Property<T> key, T value) {
        return state.trySetValue(canonical(state,key),value);
    }
    public static <T extends Comparable<T>, S> S cycle(StateHolder<?,S> state, Property<T> key) {
        return state.cycle(canonical(state,key));
    }
    public static ImmutableMap<Property<?>, Comparable<?>> getValues(StateHolder<?,?> state) {
        return STATES.computeIfAbsent(state,key -> ImmutableMap.copyOf(key.getValues()));
    }
    public static <T> com.mojang.datafixers.util.Either<T,com.mojang.serialization.DataResult.Error<T>> get(
            com.mojang.serialization.DataResult<T> result) {
        if (result.isSuccess()) return com.mojang.datafixers.util.Either.left(result.getOrThrow());
        return com.mojang.datafixers.util.Either.right(result.error().orElseThrow());
    }
    public static <T> T getOrThrow(com.mojang.serialization.DataResult<T> result, boolean allowPartial, java.util.function.Consumer<String> errors) {
        if (allowPartial) return result.resultOrPartial(errors).orElseThrow(() -> new RuntimeException(result.error().orElseThrow().message()));
        return result.getOrThrow(message -> { errors.accept(message); return new RuntimeException(message); });
    }
    public static boolean isValidResourceLocation(String text) { return ResourceLocation.tryParse(text) != null; }
    public static ItemInteractionResult asItemResult(InteractionResult old) {
        return switch (old) {
            case SUCCESS, SUCCESS_NO_ITEM_USED -> ItemInteractionResult.SUCCESS;
            case CONSUME -> ItemInteractionResult.CONSUME;
            case CONSUME_PARTIAL -> ItemInteractionResult.CONSUME_PARTIAL;
            case PASS -> ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            case FAIL -> ItemInteractionResult.FAIL;
        };
    }
    public static InteractionResult useBase(BlockBehaviour block, BlockState state, Level level, BlockPos pos, Player player,
                                            InteractionHand hand, BlockHitResult hit) { return InteractionResult.PASS; }
    public static InteractionResult use(BlockState state, Level level, Player player, InteractionHand hand, BlockHitResult hit) {
        var result = state.useItemOn(player.getItemInHand(hand), level, player, hand, hit);
        return result == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && hand == InteractionHand.MAIN_HAND
                ? state.useWithoutItem(level, player, hit) : result.result();
    }
    public static boolean isEdible(Item item) { return item.components().has(DataComponents.FOOD); }
    public static FoodProperties getFoodProperties(Item item) { return item.components().get(DataComponents.FOOD); }
    public static int getMaxStackSize(Item item) { return item.components().getOrDefault(DataComponents.MAX_STACK_SIZE, 1); }
    public static int getMaxDamage(Item item) { return item.components().getOrDefault(DataComponents.MAX_DAMAGE, 0); }
    public static boolean canBeDepleted(Item item) { return item.components().has(DataComponents.MAX_DAMAGE); }
}
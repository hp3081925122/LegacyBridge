package com.hp.legacybridge.runtime.puzzles;

import fuzs.puzzleslib.api.core.v1.ModLoader;
import fuzs.puzzleslib.api.init.v3.registry.RegistryManager;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;

/** 旧版注册接口使用独立引用，注册顺序和实际内容仍由新版管理器负责。 */
public interface PuzzlesRegistry {
    RegistryManager manager();

    static PuzzlesRegistry instant(String modId) {
        var delegate = RegistryManager.from(modId);
        return () -> delegate;
    }

    default PuzzlesRegistry whenNotOn(ModLoader... excluded) {
        var delegate = manager().whenNotOn(excluded);
        return () -> delegate;
    }

    interface Ref<T> {
        Holder.Reference<T> reference();
        default T get() { return reference().value(); }
        default Holder<T> holder() { return reference(); }
        default ResourceKey<T> getResourceKey() { return reference().key(); }
        default ResourceLocation getResourceLocation() { return getResourceKey().location(); }
        default ResourceKey<?> getRegistryKey() { return getResourceKey().registryKey(); }
        default boolean isPresent() { return reference().isBound(); }
        default boolean isEmpty() { return !isPresent(); }
    }

    private static <T> Ref<T> wrap(Holder.Reference<T> value) { return () -> value; }

    default <T> Ref<T> placeholder(ResourceKey<? extends Registry<? super T>> registry, String path) {
        return wrap(manager().registerLazily(registry, path));
    }
    default Ref<Block> registerBlock(String path, Supplier<Block> factory) {
        return wrap(manager().registerBlock(path, factory));
    }
    default Ref<Item> registerItem(String path, Supplier<Item> factory) {
        return wrap(manager().registerItem(path, factory));
    }
    default Ref<Item> registerBlockItem(Ref<Block> block) {
        return wrap(manager().registerBlockItem(block.holder()));
    }
    default Ref<Item> registerBlockItem(Ref<Block> block, Item.Properties properties) {
        return wrap(manager().registerBlockItem(block.holder(), properties));
    }
    default Ref<SoundEvent> registerSoundEvent(String path) {
        return wrap(manager().registerSoundEvent(path));
    }
    default <T extends BlockEntity> Ref<BlockEntityType<T>> registerBlockEntityType(String path, Supplier<BlockEntityType.Builder<T>> factory) {
        return wrap(manager().registerBlockEntityType(path, factory));
    }
    default <T extends AbstractContainerMenu> Ref<MenuType<T>> registerMenuType(String path, Supplier<MenuType.MenuSupplier<T>> factory) {
        return wrap(manager().registerMenuType(path, factory));
    }
    default TagKey<EntityType<?>> registerEntityTypeTag(String path) {
        return TagKey.create(Registries.ENTITY_TYPE, manager().makeKey(path));
    }
    default TagKey<Item> registerItemTag(String path) {
        return TagKey.create(Registries.ITEM, manager().makeKey(path));
    }

    record Poi(int ticketCount, int searchDistance, Iterable<Block> blocks) {
        public static Poi of(int tickets, int distance, Block... blocks) { return of(tickets, distance, List.of(blocks)); }
        public static Poi of(int tickets, int distance, Iterable<Block> blocks) { return new Poi(tickets,distance,blocks); }
        PoiType create() {
            Set<BlockState> states = new LinkedHashSet<>();
            for (var block : blocks) states.addAll(block.getStateDefinition().getPossibleStates());
            return new PoiType(Set.copyOf(states), ticketCount, searchDistance);
        }
    }

    default Ref<PoiType> registerPoiTypeBuilder(String path, Supplier<Poi> factory) {
        // 必须等方块注册完成后再向旧工厂取值。
        return wrap(manager().register(Registries.POINT_OF_INTEREST_TYPE, path, () -> factory.get().create()));
    }
}

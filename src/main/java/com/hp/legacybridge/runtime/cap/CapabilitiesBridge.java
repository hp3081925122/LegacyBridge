package com.hp.legacybridge.runtime.cap;

import com.hp.legacybridge.runtime.Stacks;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.*;
import static com.hp.legacybridge.runtime.cap.ForgeCapabilities.*;

public final class CapabilitiesBridge {
    private static final List<String> HOOKS = Arrays.asList(System.getProperty("legacybridge.internal.hooks","").split(","));
    static final boolean ATTACH = HOOKS.contains("CapsAttach");
    private static final Set<String> MODS = new HashSet<>(Arrays.asList(System.getProperty("legacybridge.internal.mods","").split(",")));
    private static final String KEY = "legacybridge:forge_caps";
    private static final String LEGACY = "ForgeCaps";
    private CapabilitiesBridge() {}

    public static void setup(IEventBus modBus) {
        if (!HOOKS.contains("Caps")) return;
        modBus.addListener(EventPriority.LOWEST,RegisterCapabilitiesEvent.class,CapabilitiesBridge::register);
        var game = NeoForge.EVENT_BUS;
        game.addListener(EventPriority.HIGHEST,LevelEvent.Load.class,CapabilitiesBridge::openLevel);
        game.addListener(EventPriority.LOWEST,LevelEvent.Unload.class,event -> {
            if (event.getLevel() instanceof Host h) h.invalidateCaps();
        });
        game.addListener(EventPriority.HIGHEST,ChunkDataEvent.Load.class,event -> {
            if (event.getChunk() instanceof LevelChunk chunk) restore(chunk,event.getData());
        });
        game.addListener(EventPriority.HIGHEST,ChunkDataEvent.Save.class,event -> {
            if (event.getChunk() instanceof LevelChunk chunk) store(chunk,event.getData());
        });
        game.addListener(EventPriority.LOWEST,ChunkEvent.Unload.class,event -> {
            if (event.getChunk() instanceof LevelChunk chunk) {
                ((Host)chunk).invalidateCaps();
                for (var be : chunk.getBlockEntities().values()) {
                    if (!be.isRemoved()) ((Host)be).invalidateCaps();
                }
            }
        });
    }

    public static <T extends ICapabilityProvider> CapabilityDispatcher gatherCapabilities(Class<? extends T> base, T object) {
        return gatherCapabilities(base,object,null);
    }
    public static <T extends ICapabilityProvider> CapabilityDispatcher gatherCapabilities(Class<? extends T> base, T object, ICapabilityProvider parent) {
        var state = new CapabilityState();
        state.attach(base,object,parent,null);
        return state.dispatch;
    }
    static void initialize(Host host, CapabilityState state) {
        Object target = host;
        if (target instanceof ItemStack stack) {
            if (stack.isEmpty()) return;
            var data = Stacks.getTagElement(stack,KEY);
            var item = (ItemProvider)stack.getItem();
            state.attach(ItemStack.class,stack,item.initCapabilities(stack,data),data);
        } else if (ATTACH) {
            if (target instanceof Entity) state.attach(Entity.class,target,null,null);
            else if (target instanceof BlockEntity) state.attach(BlockEntity.class,target,null,null);
            else if (target instanceof LevelChunk) state.attach(LevelChunk.class,target,null,null);
            else if (target instanceof Level) state.attach(Level.class,target,null,null);
        }
    }
    public static void store(Object target, CompoundTag tag) {
        var data = ((Host)target).serializeCaps();
        if (data != null) tag.put(LEGACY,data);
    }
    public static void restore(Object target, CompoundTag tag) {
        if (tag.contains(LEGACY,Tag.TAG_COMPOUND)) ((Host)target).deserializeCaps(tag.getCompound(LEGACY));
    }
    private static void openLevel(LevelEvent.Load event) {
        if (!ATTACH || !(event.getLevel() instanceof Level level)) return;
        var dispatch = ((Host)level).getCapabilities();
        if (!(level instanceof ServerLevel server) || dispatch == null || !dispatch.writesData()) return;
        var factory = new SavedData.Factory<>(() -> new WorldData(dispatch), (data,context) -> {
            dispatch.deserializeNBT(context,data);
            return new WorldData(dispatch);
        });
        server.getDataStorage().computeIfAbsent(factory,"capabilities");
    }
    private static final class WorldData extends SavedData {
        private final CapabilityDispatcher storage;
        private WorldData(CapabilityDispatcher storage) { this.storage = storage; }
        @Override public CompoundTag save(CompoundTag data, HolderLookup.Provider context) { return storage.serializeNBT(context); }
        @Override public boolean isDirty() { return true; }
    }

    /** 仅已求值、可序列化的能力参与写回，复制时把可变状态冻结到单独的数据组件中。 */
    public static void sync(ItemStack stack) {
        if (!((Object)stack instanceof Host host)) return;
        var state = host.legacybridge$current();
        if (state == null || state.writing || state.dispatch == null || !state.dispatch.writesData() || stack.isEmpty()) return;
        state.writing = true;
        try {
            var data = state.save();
            if (!data.equals(Stacks.getTagElement(stack,KEY))) Stacks.addTagElement(stack,KEY,data.copy());
        } finally { state.writing = false; }
    }
    public static void reload(ItemStack stack, CompoundTag data) {
        if ((Object)stack instanceof Host host && host.legacybridge$current() != null) host.deserializeCaps(data);
    }

    /** 反向提供能力时，禁止同一请求从原生查询再次绕回。不同对象和不同能力仍能嵌套查询。 */
    private record Request(Object target, Capability<?> type, Request previous) {}
    private static final ThreadLocal<Request> CURRENT = new ThreadLocal<>();
    static boolean exporting(Object target,Capability<?> type) {
        for (Request p = CURRENT.get(); p != null; p = p.previous())
            if (p.target() == target && p.type() == type) return true;
        return false;
    }
    private static <T> T offer(Object target, Capability<T> type, Direction side) {
        if (exporting(target,type)) return null;
        var previous = CURRENT.get();
        CURRENT.set(new Request(target,type,previous));
        try { return ((ICapabilityProvider)target).getCapability(type,side).orElse(null); }
        finally { if (previous == null) CURRENT.remove(); else CURRENT.set(previous); }
    }
    @SuppressWarnings("unchecked")
    static <T> T query(Object target, Capability<T> type, Direction side) {
        Object value = null;
        if (target instanceof BlockEntity be && be.hasLevel() && !be.isRemoved()) {
            var level = be.getLevel();
            if (type == ITEM_HANDLER) value = level.getCapability(Capabilities.ItemHandler.BLOCK,be.getBlockPos(),be.getBlockState(),be,side);
            if (type == ENERGY) value = level.getCapability(Capabilities.EnergyStorage.BLOCK,be.getBlockPos(),be.getBlockState(),be,side);
            if (type == FLUID_HANDLER) value = level.getCapability(Capabilities.FluidHandler.BLOCK,be.getBlockPos(),be.getBlockState(),be,side);
        } else if (target instanceof ItemStack stack) {
            if (type == ITEM_HANDLER) value = stack.getCapability(Capabilities.ItemHandler.ITEM);
            if (type == ENERGY) value = stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if (type == FLUID_HANDLER_ITEM) value = stack.getCapability(Capabilities.FluidHandler.ITEM);
        } else if (target instanceof Entity entity) {
            if (type == ITEM_HANDLER) value = side == null ? entity.getCapability(Capabilities.ItemHandler.ENTITY)
                    : entity.getCapability(Capabilities.ItemHandler.ENTITY_AUTOMATION,side);
            if (type == ENERGY) value = entity.getCapability(Capabilities.EnergyStorage.ENTITY,side);
            if (type == FLUID_HANDLER) value = entity.getCapability(Capabilities.FluidHandler.ENTITY,side);
        }
        return (T)value;
    }
    static boolean legacyContainer(BlockEntity be) {
        var id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType());
        return id != null && MODS.contains(id.getNamespace());
    }
    @SuppressWarnings("unchecked")
    public static LazyOptional<? extends net.neoforged.neoforge.items.IItemHandler>[] create(
            net.minecraft.world.WorldlyContainer inventory,Direction... sides) {
        LazyOptional<net.neoforged.neoforge.items.IItemHandler>[] handlers = new LazyOptional[sides.length];
        for (int i = 0;i < sides.length;i++) {
            var side = sides[i];
            handlers[i] = LazyOptional.of(() -> new net.neoforged.neoforge.items.wrapper.SidedInvWrapper(inventory,side));
        }
        return handlers;
    }
    private static boolean applies(ResourceLocation id) {
        return id != null && (ATTACH || MODS.contains(id.getNamespace()));
    }
    private static void register(RegisterCapabilitiesEvent event) {
        for (var type : BuiltInRegistries.BLOCK_ENTITY_TYPE) {
            if (!applies(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type))) continue;
            event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,type,(be,side) -> offer(be,ITEM_HANDLER,side));
            event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK,type,(be,side) -> offer(be,ENERGY,side));
            event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,type,(be,side) -> offer(be,FLUID_HANDLER,side));
        }
        for (var type : BuiltInRegistries.ENTITY_TYPE) {
            if (!applies(BuiltInRegistries.ENTITY_TYPE.getKey(type))) continue;
            event.registerEntity(Capabilities.ItemHandler.ENTITY,type,(entity,side) -> offer(entity,ITEM_HANDLER,null));
            event.registerEntity(Capabilities.ItemHandler.ENTITY_AUTOMATION,type,(entity,side) -> offer(entity,ITEM_HANDLER,side));
            event.registerEntity(Capabilities.EnergyStorage.ENTITY,type,(entity,side) -> offer(entity,ENERGY,side));
            event.registerEntity(Capabilities.FluidHandler.ENTITY,type,(entity,side) -> offer(entity,FLUID_HANDLER,side));
        }
        var items = BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR && applies(BuiltInRegistries.ITEM.getKey(item))).toArray(Item[]::new);
        if (items.length != 0) {
            event.registerItem(Capabilities.ItemHandler.ITEM,(stack,ctx) -> offer(stack,ITEM_HANDLER,null),items);
            event.registerItem(Capabilities.EnergyStorage.ITEM,(stack,ctx) -> offer(stack,ENERGY,null),items);
            event.registerItem(Capabilities.FluidHandler.ITEM,(stack,ctx) -> offer(stack,FLUID_HANDLER_ITEM,null),items);
        }
    }
}
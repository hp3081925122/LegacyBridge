package com.hp.legacybridge.runtime.architectury;

import com.hp.legacybridge.runtime.net.Buffers;
import dev.architectury.fluid.FluidStack;
import java.util.Objects;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluid;

import static net.minecraft.core.component.DataComponents.CUSTOM_DATA;

/** 旧包直接修改返回的复合标签。仅使用栈自己的自定义数据，保留其余原生组件。 */
public final class ArchitecturyFluids {
    private static final String PATCH = "legacybridge:fluid_components";
    private ArchitecturyFluids() {}

    public static FluidStack create(Fluid fluid, long amount, CompoundTag tag) {
        return create(() -> fluid, amount, tag);
    }
    public static FluidStack create(Supplier<Fluid> fluid, long amount, CompoundTag tag) {
        var stack = FluidStack.create(fluid, amount);
        if (tag != null && !stack.isEmpty()) setTag(stack, tag);
        return stack;
    }
    public static CompoundTag getTag(FluidStack stack) {
        var data = stack.get(CUSTOM_DATA);
        return data == null ? null : data.getUnsafe();
    }
    public static boolean hasTag(FluidStack stack) { return getTag(stack) != null; }
    public static void setTag(FluidStack stack, CompoundTag tag) {
        if (tag == null) stack.remove(CUSTOM_DATA);
        else stack.set(CUSTOM_DATA, CustomData.of(tag));
    }
    public static CompoundTag getOrCreateTag(FluidStack stack) {
        if (!hasTag(stack)) setTag(stack, new CompoundTag());
        return getTag(stack);
    }
    public static CompoundTag getChildTag(FluidStack stack, String key) {
        var tag = getTag(stack);
        return tag == null ? null : tag.getCompound(key);
    }
    public static CompoundTag getOrCreateChildTag(FluidStack stack, String key) {
        var tag = getOrCreateTag(stack);
        var child = tag.getCompound(key);
        if (!tag.contains(key, Tag.TAG_COMPOUND)) tag.put(key, child);
        return child;
    }
    public static void removeChildTag(FluidStack stack, String key) {
        var tag = getTag(stack);
        if (tag != null) tag.remove(key);
    }
    public static boolean isTagEqual(FluidStack stack, FluidStack other) {
        return Objects.equals(getTag(stack), getTag(other));
    }

    public static FluidStack read(CompoundTag tag) {
        var id = ResourceLocation.tryParse(tag.getString("FluidName"));
        if (id == null || !BuiltInRegistries.FLUID.containsKey(id)) return FluidStack.empty();
        var stack = create(BuiltInRegistries.FLUID.get(id), tag.getLong("Amount"),
                tag.contains("Tag", Tag.TAG_COMPOUND) ? tag.getCompound("Tag") : null);
        if (!stack.isEmpty() && tag.contains(PATCH)) {
            var ops = Buffers.access().createSerializationContext(NbtOps.INSTANCE);
            stack.applyComponents(DataComponentPatch.CODEC.parse(ops, tag.get(PATCH)).getOrThrow()
                    .forget(type -> type == CUSTOM_DATA));
        }
        return stack;
    }
    public static CompoundTag write(FluidStack stack, CompoundTag tag) {
        tag.putString("FluidName", BuiltInRegistries.FLUID.getKey(stack.getFluid()).toString());
        long amount = stack.getAmount();
        if (amount <= Integer.MAX_VALUE) tag.putInt("Amount", (int) amount);
        else tag.putLong("Amount", amount);
        var data = getTag(stack);
        if (data != null) tag.put("Tag", data.copy());
        else tag.remove("Tag");
        var other = stack.getPatch().forget(type -> type == CUSTOM_DATA);
        if (other.isEmpty()) tag.remove(PATCH);
        else tag.put(PATCH, DataComponentPatch.CODEC.encodeStart(
                Buffers.access().createSerializationContext(NbtOps.INSTANCE), other).getOrThrow());
        return tag;
    }
}

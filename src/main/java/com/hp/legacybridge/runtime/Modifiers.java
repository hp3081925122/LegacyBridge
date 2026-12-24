package com.hp.legacybridge.runtime;

import com.google.common.collect.MapMaker;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.item.Item;

/** 旧版按 UUID 去重，新版按资源名去重。显式保留原版的基础伤害和攻速条目。 */
public final class Modifiers {
    private Modifiers() {}
    public static final UUID BASE_ATTACK_DAMAGE_UUID = UUID.fromString("cb3f55d3-645c-4f38-a497-9c13a33db5cf");
    public static final UUID BASE_ATTACK_SPEED_UUID = UUID.fromString("fa233e1c-4180-4865-b01b-bcce9785aca3");
    private static final Map<ResourceLocation,UUID> ARMOR = Map.of(
            ResourceLocation.withDefaultNamespace("armor.boots"),UUID.fromString("845db27c-c624-495f-8c9f-6020a9a58b6b"),
            ResourceLocation.withDefaultNamespace("armor.leggings"),UUID.fromString("d8499b04-0e66-4726-ab29-64469d734e0d"),
            ResourceLocation.withDefaultNamespace("armor.chestplate"),UUID.fromString("9f3d476d-c118-4544-8365-64846904b48e"),
            ResourceLocation.withDefaultNamespace("armor.helmet"),UUID.fromString("2ad3f246-fee1-4e67-b886-69fd380bb150"));
    private static final Map<UUID,ResourceLocation> NATIVE = new ConcurrentHashMap<>();
    private static final Map<AttributeModifier,Supplier<String>> LABELS = new MapMaker().weakKeys().makeMap();
    static {
        ARMOR.forEach((key,uuid) -> NATIVE.put(uuid,key));
        NATIVE.put(BASE_ATTACK_DAMAGE_UUID, Item.BASE_ATTACK_DAMAGE_ID);
        NATIVE.put(BASE_ATTACK_SPEED_UUID, Item.BASE_ATTACK_SPEED_ID);
    }
    public static ResourceLocation key(UUID uuid) {
        ResourceLocation known = NATIVE.get(uuid);
        return known != null ? known : ResourceLocation.fromNamespaceAndPath("legacybridge", "uuid/" + uuid);
    }
    public static UUID uuid(ResourceLocation id) {
        UUID armor = ARMOR.get(id);
        if (armor != null) return armor;
        if (Item.BASE_ATTACK_DAMAGE_ID.equals(id)) return BASE_ATTACK_DAMAGE_UUID;
        if (Item.BASE_ATTACK_SPEED_ID.equals(id)) return BASE_ATTACK_SPEED_UUID;
        if (id.getNamespace().equals("legacybridge") && id.getPath().startsWith("uuid/")) {
            try { return UUID.fromString(id.getPath().substring(5)); } catch (IllegalArgumentException ignored) {}
        }
        var result = UUID.nameUUIDFromBytes(("legacybridge:attribute/" + id).getBytes(StandardCharsets.UTF_8));
        NATIVE.putIfAbsent(result,id);
        return result;
    }
    public static AttributeModifier make(UUID id, Supplier<String> name, double amount, Operation operation) {
        var modifier = new AttributeModifier(key(id),amount,operation);
        LABELS.put(modifier,name);
        return modifier;
    }
    public static AttributeModifier make(UUID id, String name, double amount, Operation operation) {
        return make(id,() -> name,amount,operation);
    }
    public static AttributeModifier make(String name, double amount, Operation operation) {
        return make(UUID.randomUUID(),name,amount,operation);
    }
    public static UUID getId(AttributeModifier modifier) { return uuid(modifier.id()); }
    public static String getName(AttributeModifier modifier) {
        var label = LABELS.get(modifier);
        return label == null ? modifier.id().toString() : label.get();
    }
    public static double getAmount(AttributeModifier modifier) { return modifier.amount(); }
    public static Operation getOperation(AttributeModifier modifier) { return modifier.operation(); }
    public static int toValue(Operation op) { return op.id(); }
    public static Operation fromValue(int number) {
        if (number < 0 || number > 2) throw new IllegalArgumentException("Invalid modifier operation " + number);
        return Operation.BY_ID.apply(number);
    }
    public static Operation valueOf(String name) {
        return switch (name) {
            case "ADDITION" -> Operation.ADD_VALUE;
            case "MULTIPLY_BASE" -> Operation.ADD_MULTIPLIED_BASE;
            case "MULTIPLY_TOTAL" -> Operation.ADD_MULTIPLIED_TOTAL;
            default -> Operation.valueOf(name);
        };
    }
    public static CompoundTag save(AttributeModifier modifier) {
        var tag = new CompoundTag();
        tag.putString("Name", getName(modifier));
        tag.putUUID("UUID", getId(modifier));
        tag.putDouble("Amount", modifier.amount());
        tag.putInt("Operation", modifier.operation().id());
        return tag;
    }
    public static AttributeModifier load(CompoundTag tag) {
        try {
            if (!tag.hasUUID("UUID")) return AttributeModifier.load(tag);
            return make(tag.getUUID("UUID"),tag.getString("Name"),tag.getDouble("Amount"),fromValue(tag.getInt("Operation")));
        } catch (IllegalArgumentException ex) {
            org.slf4j.LoggerFactory.getLogger("LegacyBridge").warn("Invalid attribute modifier",ex);
            return null;
        }
    }
    public static AttributeModifier getModifier(AttributeInstance attr, UUID id) { return attr.getModifier(key(id)); }
    public static void removeModifier(AttributeInstance attr, UUID id) { attr.removeModifier(key(id)); }
    public static boolean hasModifier(AttributeInstance attr, AttributeModifier m) { return attr.hasModifier(m.id()); }
    public static boolean removePermanentModifier(AttributeInstance attr, UUID id) {
        var entry = getModifier(attr,id);
        if (entry == null) return false;
        for (var encoded : attr.save().getList("modifiers",10)) {
            if (encoded.equals(entry.save())) return attr.removeModifier(entry.id());
        }
        return false;
    }
}
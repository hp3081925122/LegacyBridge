package com.hp.legacybridge.runtime.item;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;

/** 保留等级、注册名和前后约束。按约束排序，把高于当前等级的需求标签加入掉落限制。 */
public final class TierOrder {
    private TierOrder() {}
    public interface Ranked extends Tier {
        int getLevel();
        default TagKey<Block> getTag() { return null; }
        @Override default TagKey<Block> getIncorrectBlocksForDrops() { return incorrect(this); }
    }
    public record Custom(int level,int uses,float speed,float attack,int enchant,TagKey<Block> tag,
                         Supplier<Ingredient> repair) implements Ranked {
        @Override public int getLevel() { return level; }
        @Override public int getUses() { return uses; }
        @Override public float getSpeed() { return speed; }
        @Override public float getAttackDamageBonus() { return attack; }
        @Override public int getEnchantmentValue() { return enchant; }
        @Override public TagKey<Block> getTag() { return tag; }
        @Override public Ingredient getRepairIngredient() { return repair.get(); }
    }
    private record Order(ResourceLocation lower,ResourceLocation higher) {}
    private static final Map<ResourceLocation,Tier> TIERS = new LinkedHashMap<>();
    private static final Map<Tier,ResourceLocation> NAMES = new IdentityHashMap<>();
    private static final List<Order> RULES = new ArrayList<>();
    private static volatile List<Tier> sorted = List.of();
    static {
        ResourceLocation last = null;
        for (Tiers tier : List.of(Tiers.WOOD,Tiers.GOLD,Tiers.STONE,Tiers.IRON,Tiers.DIAMOND,Tiers.NETHERITE)) {
            var key = ResourceLocation.withDefaultNamespace(tier.name().toLowerCase(Locale.ROOT));
            TIERS.put(key,tier);
            NAMES.put(tier,key);
            if (last != null) RULES.add(new Order(last,key));
            last = key;
        }
        sorted = List.copyOf(TIERS.values());
    }
    public static int getLevel(Tier tier) {
        if (tier instanceof Ranked ranked) return ranked.getLevel();
        if (tier instanceof Tiers builtin) return switch (builtin) {
            case WOOD,GOLD -> 0;
            case STONE -> 1;
            case IRON -> 2;
            case DIAMOND -> 3;
            case NETHERITE -> 4;
        };
        var tag = tier.getIncorrectBlocksForDrops();
        for (Tiers t : Tiers.values()) if (tag.equals(t.getIncorrectBlocksForDrops())) return getLevel(t);
        throw new IllegalArgumentException("No numeric level for native tier " + tier);
    }
    public static TagKey<Block> getTag(Tier tier) {
        if (tier instanceof Ranked ranked) return ranked.getTag();
        if (tier instanceof Tiers builtin) return switch (builtin) {
            case WOOD -> Tags.Blocks.NEEDS_WOOD_TOOL;
            case GOLD -> Tags.Blocks.NEEDS_GOLD_TOOL;
            case STONE -> BlockTags.NEEDS_STONE_TOOL;
            case IRON -> BlockTags.NEEDS_IRON_TOOL;
            case DIAMOND -> BlockTags.NEEDS_DIAMOND_TOOL;
            case NETHERITE -> Tags.Blocks.NEEDS_NETHERITE_TOOL;
        };
        return null;
    }
    private static ResourceLocation name(Object value) {
        if (value instanceof ResourceLocation key) return key;
        if (value instanceof String text) return ResourceLocation.parse(text);
        if (value instanceof Tier tier && NAMES.containsKey(tier)) return NAMES.get(tier);
        throw new IllegalArgumentException("Unknown ordering constraint " + value);
    }
    public static synchronized Tier registerTier(Tier tier,ResourceLocation id,List<Object> after,List<Object> before) {
        if (TIERS.containsKey(id) || NAMES.containsKey(tier)) throw new IllegalArgumentException("Duplicate tier " + id);
        var edges = new ArrayList<Order>();
        for (Object entry : after) edges.add(new Order(name(entry),id));
        for (Object entry : before) edges.add(new Order(id,name(entry)));
        TIERS.put(id,tier);
        NAMES.put(tier,id);
        RULES.addAll(edges);
        try {
            var remaining = new LinkedHashSet<>(TIERS.keySet());
            var output = new ArrayList<Tier>();
            while (!remaining.isEmpty()) {
                var next = remaining.stream().filter(n -> RULES.stream().noneMatch(e -> e.higher.equals(n) && remaining.contains(e.lower)))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("Cyclic tier order " + remaining));
                output.add(TIERS.get(next));
                remaining.remove(next);
            }
            sorted = List.copyOf(output);
            return tier;
        } catch (RuntimeException error) {
            RULES.subList(RULES.size()-edges.size(),RULES.size()).clear();
            TIERS.remove(id);
            NAMES.remove(tier);
            throw error;
        }
    }
    public static List<Tier> getSortedTiers() { return sorted; }
    public static synchronized Tier byName(ResourceLocation id) { return TIERS.get(id); }
    public static synchronized ResourceLocation getName(Tier tier) { return NAMES.get(tier); }
    public static boolean isTierSorted(Tier tier) { return sorted.contains(tier); }
    public static List<Tier> getTiersLowerThan(Tier tier) { return sorted.stream().takeWhile(t -> t != tier).toList(); }
    public static boolean isCorrectTierForDrops(Tier tier,BlockState state) {
        var list = sorted;
        int index = list.indexOf(tier);
        if (index < 0) {
            if (!(tier instanceof Ranked)) return !state.is(tier.getIncorrectBlocksForDrops());
            int level = getLevel(tier);
            return (level >= 3 || !state.is(BlockTags.NEEDS_DIAMOND_TOOL)) && (level >= 2 || !state.is(BlockTags.NEEDS_IRON_TOOL))
                    && (level >= 1 || !state.is(BlockTags.NEEDS_STONE_TOOL));
        }
        for (int i = index + 1; i < list.size(); i++) {
            var tag = getTag(list.get(i));
            if (tag != null && state.is(tag)) return false;
        }
        return true;
    }
    static TagKey<Block> incorrect(Ranked tier) {
        var key = getName(tier);
        if (key == null) return switch (tier.getLevel()) {
            case 0 -> BlockTags.INCORRECT_FOR_WOODEN_TOOL;
            case 1 -> BlockTags.INCORRECT_FOR_STONE_TOOL;
            case 2 -> BlockTags.INCORRECT_FOR_IRON_TOOL;
            case 3 -> BlockTags.INCORRECT_FOR_DIAMOND_TOOL;
            default -> tier.getLevel() < 0 ? BlockTags.INCORRECT_FOR_WOODEN_TOOL : BlockTags.INCORRECT_FOR_NETHERITE_TOOL;
        };
        return TagKey.create(Registries.BLOCK,ResourceLocation.fromNamespaceAndPath("legacybridge","incorrect_for/" + key.getNamespace() + "/" + key.getPath()));
    }
    public static void include(String directory,Map<ResourceLocation,List<TagLoader.EntryWithSource>> target) {
        if (!Registries.tagsDirPath(Registries.BLOCK).equals(directory)) return;
        var list = sorted;
        if (list.size() <= 6) return;
        for (int i=0;i<list.size();i++) {
            Tier tier = list.get(i);
            var id = tier.getIncorrectBlocksForDrops().location();
            var out = target.computeIfAbsent(id,k -> new ArrayList<>());
            for (int n=i+1;n<list.size();n++) {
                if (tier instanceof Tiers && list.get(n) instanceof Tiers) continue;
                var tag = getTag(list.get(n));
                if (tag == null || id.equals(tag.location())) continue;
                out.add(0,new TagLoader.EntryWithSource(TagEntry.optionalTag(tag.location()),"legacybridge"));
            }
        }
    }
}
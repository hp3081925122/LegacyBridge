package com.hp.legacybridge.boot;

import java.util.*;

/** 两个加载阶段各编译一份，数据包、硬编码标签和可选默认值使用同一转换规则。 */
public final class TagRoutes {
    private static final Map<String,String> CONVENTIONS = Map.ofEntries(
            Map.entry("string","strings"), Map.entry("leather","leathers"), Map.entry("slimeballs","slime_balls"),
            Map.entry("gunpowder","gunpowders"), Map.entry("ender_pearls","ender_pearls"), Map.entry("gravel","gravels"),
            Map.entry("stone","stones"), Map.entry("glass","glass_blocks"), Map.entry("glass/colorless","glass_blocks/colorless"),
            Map.entry("glass/tinted","glass_blocks/tinted"), Map.entry("sand","sands"), Map.entry("sand/colorless","sands/colorless"),
            Map.entry("sand/red","sands/red"), Map.entry("sandstone","sandstone/blocks"), Map.entry("netherrack","netherracks"),
            Map.entry("end_stones","end_stones"), Map.entry("bones","bones"), Map.entry("cobblestone","cobblestones"),
            Map.entry("tools/bows","tools/bow"), Map.entry("tools/crossbows","tools/crossbow"),
            Map.entry("tools/fishing_rods","tools/fishing_rod"), Map.entry("tools/shears","tools/shear"),
            Map.entry("tools/shields","tools/shield"), Map.entry("tools/tridents","tools/spear"));
    private TagRoutes() {}
    public static String tag(String id) {
        boolean ref = id.startsWith("#");
        String key = ref ? id.substring(1) : id;
        if (!key.startsWith("forge:")) return id;
        String name = key.substring(6);
        String dest;
        if (name.startsWith("tools/") && Set.of("swords","pickaxes","axes","hoes","shovels").contains(name.substring(6)))
            dest = "minecraft:" + name.substring(6);
        else if (name.equals("enchanting_fuels") || name.equals("needs_netherite_tool") || name.equals("needs_gold_tool")
                || name.equals("needs_wood_tool")) dest = "neoforge:" + name;
        else if (name.startsWith("cobblestone/")) dest = "c:cobblestones/" + name.substring(12);
        else dest = "c:" + CONVENTIONS.getOrDefault(name, name);
        return (ref ? "#" : "") + dest;
    }
}

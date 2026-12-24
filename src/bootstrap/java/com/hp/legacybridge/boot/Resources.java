package com.hp.legacybridge.boot;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** 仅处理受版本变化影响的数据目录和明确的字段。用户文本、资源路径与未知配方保持原值。 */
public final class Resources {
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final Map<String,String> DATA = Map.of(
            "recipes", "recipe", "advancements", "advancement", "loot_tables", "loot_table",
            "predicates", "predicate", "structures", "structure", "item_modifiers", "item_modifier",
            "functions", "function", "forge", "neoforge");
    private static final Map<String,String> TAGS = Map.of(
            "blocks", "block", "items", "item", "entity_types", "entity_type", "fluids", "fluid",
            "game_events", "game_event", "functions", "function", "enchantments", "enchantment");
    private static final Set<String> STANDARD = Set.of("crafting_shapeless", "crafting_shaped", "smelting", "blasting",
            "smoking", "campfire_cooking", "stonecutting", "smithing_transform");
    private Resources() {}
    public static String tag(String id) { return TagRoutes.tag(id); }
    public static String path(String input) {
        if (!input.startsWith("data/")) return input;
        String[] parts = input.split("/", 5);
        if (parts.length < 4) return input;
        parts[2] = DATA.getOrDefault(parts[2], parts[2]);
        if (parts[2].equals("tags") && parts.length == 5) {
            parts[3] = TAGS.getOrDefault(parts[3], parts[3]);
            if (parts[1].equals("forge") && parts[4].endsWith(".json")) {
                String[] converted = tag("forge:" + parts[4].substring(0, parts[4].length() - 5)).split(":", 2);
                parts[1] = converted[0]; parts[4] = converted[1] + ".json";
            }
        }
        if ((parts[2].equals("loot_modifiers") || parts[2].equals("data_maps")) && parts[1].equals("forge")) parts[1] = "neoforge";
        return String.join("/", parts);
    }
    public static boolean candidate(String name) {
        if (name.equals("pack.mcmeta")) return true;
        if (!name.endsWith(".json")) return false;
        if (name.startsWith("assets/")) return name.contains("/models/");
        if (!name.startsWith("data/")) return false;
        // 其他模组的自定义数据目录由对应的加载器解释，不能假设都是原版格式。
        var route=name.split("/",4);
        if (route.length!=4) return false;
        String kind=DATA.getOrDefault(route[2],route[2]);
        return switch (kind) {
            case "recipe","advancement","loot_table","item_modifier","predicate","tags","worldgen",
                 "loot_modifiers","data_maps","neoforge","dimension","dimension_type","damage_type","trim_material",
                 "trim_pattern","chat_type","banner_pattern","painting_variant","instrument","jukebox_song","enchantment" -> true;
            default -> false;
        };
    }
    public static byte[] convert(String name, String content, Set<String> problems) {
        if (name.startsWith("assets/") && !content.contains("forge:")) return null;
        JsonElement parsed;
        try { parsed = JsonParser.parseString(content); }
        catch (JsonParseException ex) { problems.add("Invalid JSON " + name + ": " + ex.getMessage()); return null; }
        if (parsed.isJsonArray() && (name.contains("/item_modifier/") || name.contains("/predicate/"))) {
            walk(parsed,false,true,0);
            return JSON.toJson(parsed).getBytes(StandardCharsets.UTF_8);
        }
        if (!parsed.isJsonObject()) return null;
        JsonObject root = parsed.getAsJsonObject();
        if (name.equals("pack.mcmeta")) {
            if (root.has("pack") && root.get("pack").isJsonObject()) {
                var pack = root.getAsJsonObject("pack");
                pack.addProperty("pack_format", 34);
                var range = new JsonArray(); range.add(34); range.add(48);
                pack.add("supported_formats", range);
            }
        } else if (name.startsWith("assets/")) {
            rewriteModel(root);
        } else {
            String[] route = name.split("/", 4);
            if (route.length != 4) return null;
            boolean tags = route[2].equals("tags");
            if (route[2].equals("recipe")) {
                recipe(root, name, problems);
            } else if (route[2].equals("advancement")) {
                if (root.has("display") && root.get("display").isJsonObject()) {
                    var display = root.getAsJsonObject("display");
                    if (display.has("icon") && display.get("icon").isJsonObject()) stack(display.getAsJsonObject("icon"));
                }
            }
            if (root.has("conditions") && (route[2].equals("recipe") || route[2].equals("advancement")
                    || tags || route[2].equals("neoforge"))) move(root, "conditions", "neoforge:conditions");
            walk(root, tags && (route[3].startsWith("item/") || route[3].startsWith("block/")), route[2].equals("loot_table") || route[2].equals("predicate")
                    || route[2].equals("item_modifier") || route[2].equals("advancement"), 0);
        }
        return JSON.toJson(root).getBytes(StandardCharsets.UTF_8);
    }
    static void rewriteModel(JsonElement value) {
        if (value.isJsonArray()) { for (var item : value.getAsJsonArray()) rewriteModel(item); }
        if (!value.isJsonObject()) return;
        var obj = value.getAsJsonObject();
        for (var entry : obj.entrySet()) {
            if (entry.getKey().equals("loader") || entry.getKey().equals("render_type")) {
                var id = string(entry.getValue());
                if (id.startsWith("forge:")) entry.setValue(new JsonPrimitive("neoforge:" + id.substring(6)));
            } else rewriteModel(entry.getValue());
        }
    }
    private static void recipe(JsonObject root, String path, Set<String> issues) {
        String id = string(root.get("type"));
        if (id.startsWith("minecraft:")) id = id.substring(10);
        if (id.equals("forge:conditional")) {
            var variants = root.get("recipes");
            if (variants != null && variants.isJsonArray() && variants.getAsJsonArray().size() == 1) {
                var v = variants.getAsJsonArray().get(0).getAsJsonObject();
                var body = v.getAsJsonObject("recipe");
                if (body != null && !root.has("conditions") && !body.has("conditions")) {
                    root.remove("type"); root.remove("recipes");
                    for (var e : body.entrySet()) root.add(e.getKey(), e.getValue());
                    if (v.has("conditions")) root.add("conditions", v.get("conditions"));
                    recipe(root, path, issues);
                    return;
                }
            }
            issues.add("Multiple conditional recipe branches " + path);
            return;
        }
        if (!STANDARD.contains(id)) return;
        var result = root.get("result");
        if (result == null) { issues.add("Missing recipe result " + path); return; }
        if (result.isJsonPrimitive()) {
            var out = new JsonObject(); out.add("id", result);
            if (root.has("count")) out.add("count", root.remove("count"));
            root.add("result", out);
        } else if (result.isJsonObject()) stack(result.getAsJsonObject());
    }
    private static void stack(JsonObject stack) {
        move(stack, "item", "id");
        if (stack.has("nbt")) {
            var components = stack.has("components") ? stack.getAsJsonObject("components") : new JsonObject();
            components.add("minecraft:custom_data", stack.remove("nbt"));
            stack.add("components", components);
        }
    }
    private static void move(JsonObject obj, String old, String next) {
        if (obj.has(old) && !obj.has(next)) obj.add(next, obj.remove(old));
    }
    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : "";
    }
    private static String legacyId(String id) {
        return switch (id) {
            case "minecraft:scute", "scute" -> "minecraft:turtle_scute";
            case "minecraft:grass", "grass" -> "minecraft:short_grass";
            default -> id;
        };
    }
    private static void rewriteIds(JsonArray ids) {
        for (int i = 0; i < ids.size(); i++) {
            var s = string(ids.get(i));
            if (!s.equals(legacyId(s))) ids.set(i, new JsonPrimitive(legacyId(s)));
        }
    }
    private static void walk(JsonElement value, boolean tagFile, boolean predicates, int depth) {
        if (depth > 180) throw new IllegalArgumentException("Too many nested JSON objects");
        if (value.isJsonArray()) {
            var seq = value.getAsJsonArray();
            for (int i = 0; i < seq.size(); i++) {
                String s = string(seq.get(i));
                if (s.startsWith("#forge:")) seq.set(i, new JsonPrimitive(tag(s)));
                else walk(seq.get(i), tagFile, predicates, depth + 1);
            }
        }
        if (!value.isJsonObject()) return;
        var obj = value.getAsJsonObject();
        if (predicates) loot(obj);
        unpackProvider(obj);
        for (var e : obj.entrySet()) {
            String key = e.getKey();
            String s = string(e.getValue());
            if (s.startsWith("#forge:") || key.equals("tag") && s.startsWith("forge:"))
                e.setValue(new JsonPrimitive(tag(s)));
            else if ((key.equals("type") || key.equals("condition") || key.equals("function")) && s.startsWith("forge:"))
                e.setValue(new JsonPrimitive("neoforge:" + s.substring(6)));
            else if (key.equals("item") || key.equals("block") || key.equals("id") || key.equals("Name")
                    || key.equals("name") && Set.of("minecraft:item","item").contains(string(obj.get("type")))) {
                if (!s.equals(legacyId(s))) e.setValue(new JsonPrimitive(legacyId(s)));
                else walk(e.getValue(), tagFile, predicates, depth + 1);
            } else {
                if (e.getValue().isJsonArray() && (tagFile && key.equals("values") || key.equals("items") || key.equals("blocks")))
                    rewriteIds(e.getValue().getAsJsonArray());
                walk(e.getValue(), tagFile, predicates, depth + 1);
            }
        }
    }
    private static void unpackProvider(JsonObject obj) {
        String type = string(obj.get("type"));
        if (!obj.has("value") || !obj.get("value").isJsonObject()) return;
        if (!Set.of("minecraft:uniform", "minecraft:biased_to_bottom", "minecraft:very_biased_to_bottom",
                "minecraft:clamped", "minecraft:clamped_normal", "minecraft:trapezoid", "minecraft:weighted_list").contains(type)) return;
        var fields = obj.getAsJsonObject("value");
        if (!(fields.has("min_inclusive") && (fields.has("max_inclusive") || fields.has("max_exclusive"))
                || fields.has("min") && fields.has("max") || fields.has("distribution"))) return;
        if (fields.keySet().stream().anyMatch(obj::has)) return;
        obj.remove("value");
        for (var pair : fields.entrySet()) obj.add(pair.getKey(), pair.getValue());
    }
    private static void loot(JsonObject obj) {
        String fn = string(obj.get("function"));
        if ((fn.equals("minecraft:set_attributes") || fn.equals("set_attributes")) && obj.has("modifiers")) {
            obj.addProperty("function","legacybridge:set_attributes");
            for (var entry : obj.getAsJsonArray("modifiers")) {
                var attr = entry.getAsJsonObject();
                String operation = string(attr.get("operation"));
                attr.addProperty("operation", switch (operation) {
                    case "addition" -> "add_value";
                    case "multiply_base" -> "add_multiplied_base";
                    case "multiply_total" -> "add_multiplied_total";
                    default -> operation;
                });
                if (attr.has("slot") && attr.get("slot").isJsonPrimitive()) {
                    var slots = new JsonArray();
                    slots.add(attr.remove("slot"));
                    attr.add("slot",slots);
                }
            }
        }
        if (fn.equals("minecraft:looting_enchant")) {
            obj.addProperty("function", "minecraft:enchanted_count_increase");
            obj.addProperty("enchantment", "minecraft:looting");
        } else if (fn.equals("minecraft:set_nbt") || fn.equals("set_nbt")) obj.addProperty("function", "minecraft:set_custom_data");
        else if (fn.equals("minecraft:copy_nbt") || fn.equals("copy_nbt")) obj.addProperty("function","minecraft:copy_custom_data");
        if (string(obj.get("type")).equals("minecraft:loot_table")) move(obj, "name", "value");
        String c = string(obj.get("condition"));
        if (c.equals("minecraft:alternative")) obj.addProperty("condition", "minecraft:any_of");
        if (c.equals("minecraft:random_chance_with_looting") && obj.has("chance") && obj.has("looting_multiplier")) {
            float start = obj.remove("chance").getAsFloat();
            float step = obj.remove("looting_multiplier").getAsFloat();
            obj.addProperty("condition", "minecraft:random_chance_with_enchanted_bonus");
            obj.addProperty("enchantment", "minecraft:looting");
            obj.addProperty("unenchanted_chance", start);
            JsonObject linear = new JsonObject();
            linear.addProperty("type", "minecraft:linear"); linear.addProperty("base", start + step); linear.addProperty("per_level_above_first", step);
            obj.add("enchanted_chance", linear);
        }
        if (obj.has("enchantments") && obj.get("enchantments").isJsonArray() && !obj.has("function")) {
            var tests = obj.has("predicates") ? obj.getAsJsonObject("predicates") : new JsonObject();
            var list = obj.remove("enchantments").getAsJsonArray();
            for (var entry : list) if (entry.isJsonObject()) move(entry.getAsJsonObject(), "enchantment", "enchantments");
            tests.add("minecraft:enchantments", list);
            obj.add("predicates", tests);
        }
    }
}
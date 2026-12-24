package com.hp.legacybridge.boot;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import org.objectweb.asm.Opcodes;

import static com.hp.legacybridge.boot.Api.*;

/** 按加载器声明转换访问规则、注入配置和嵌套依赖。只对本次候选的符号视图生效。 */
final class Extensions {
    private static final String AT = "META-INF/accesstransformer.cfg";
    private static final String JIJ = "META-INF/jarjar/metadata.json";
    private final Api api;
    private final Names names;
    private final Set<String> errors;
    final Map<String,byte[]> overlay = new LinkedHashMap<>();
    final Set<String> hidden = new HashSet<>();
    final Map<String,Map<String,String>> refmaps = new HashMap<>();
    private final Set<String> seenConfigs = new HashSet<>();
    Extensions(Api api, Names names, Set<String> errors) {
        this.api = api; this.names = names; this.errors = errors;
    }
    private static String entry(ZipFile zip, String path) throws IOException {
        ZipEntry e = zip.getEntry(path);
        if (e == null || e.isDirectory()) throw new IOException("Missing declared resource " + path);
        return Archive.text(zip, e);
    }
    void read(Archive.Input input, ZipFile zip) throws IOException {
        Config config = new TomlParser().parse(input.metadata());
        List<Config> rules = config.getOrElse("accessTransformers", List.<Config>of());
        if (rules.isEmpty() && zip.getEntry(AT) != null) access(zip, AT);
        for (Config rule : rules) access(zip, rule.getOrElse("file", AT));
        for (Config declaration : config.getOrElse("mixins", List.<Config>of()))
            mixin(zip, declaration.getOrElse("config", ""));
        if (zip.getEntry(JIJ) != null) nested(zip);
    }
    private static int change(int existing, String change) {
        int desired = change.startsWith("public") ? Opcodes.ACC_PUBLIC : Opcodes.ACC_PROTECTED;
        if ((existing & Opcodes.ACC_PUBLIC) == 0) {
            existing = (existing & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | desired;
        }
        if (change.endsWith("-f")) existing &= ~Opcodes.ACC_FINAL;
        if (change.endsWith("+f")) existing |= Opcodes.ACC_FINAL;
        return existing;
    }
    private void access(ZipFile zip, String file) throws IOException {
        var result = new StringBuilder();
        for (String line : entry(zip, file).split("\\R")) {
            String rule = line.split("#", 2)[0].trim();
            if (rule.isEmpty()) continue;
            String[] parts = rule.split("\\s+");
            if (parts.length < 2 || parts.length > 3 || !parts[0].matches("(public|protected)([-+]f)?")) {
                errors.add("Unsupported access rule " + rule); continue;
            }
            String owner = names.map(parts[1].replace('.', '/'));
            var shape = api.type(owner);
            if (shape == null && tracked(owner)) {
                errors.add("Missing access target " + owner); continue;
            }
            String member = "";
            if (parts.length == 3) {
                String raw = parts[2];
                int paren = raw.indexOf('(');
                if (raw.equals("*") || raw.equals("*()")) {
                    errors.add("Unbounded cross-version access rule " + rule);
                    continue;
                }
                member = paren == -1 ? api.rename(raw) :
                        names.mapMethodName(owner, raw.substring(0, paren), raw.substring(paren)) + names.mapMethodDesc(raw.substring(paren));
                if (member.startsWith("m_") || member.startsWith("f_")) {
                    errors.add("Unresolved access rule " + rule); continue;
                }
                if (shape != null) {
                    Map<String,Integer> all = new HashMap<>(shape.entries());
                    String key = member;
                    if (paren == -1) {
                        String start = member + ":";
                        key = all.keySet().stream().filter(k -> k.startsWith(start)).findFirst().orElse(null);
                    }
                    if (key == null || !all.containsKey(key)) {
                        errors.add("Missing access member " + owner + "." + member); continue;
                    }
                    all.put(key, change(all.get(key), parts[0]));
                    api.add(owner, new Shape(shape.flags(), shape.parents(), all));
                }
            } else if (shape != null) {
                api.add(owner, new Shape(change(shape.flags(), parts[0]), shape.parents(), shape.entries()));
            }
            result.append(parts[0]).append(' ').append(owner.replace('/', '.'));
            if (!member.isEmpty()) result.append(' ').append(member);
            result.append('\n');
        }
        overlay.put(file, result.toString().getBytes(StandardCharsets.UTF_8));
    }
    private void mixin(ZipFile zip, String path) throws IOException {
        if (!seenConfigs.add(path)) return;
        if (zip.getEntry(path) == null) {
            errors.add("External Mixin configuration " + path);
            return;
        }
        var config = JsonParser.parseString(entry(zip, path)).getAsJsonObject();
        if (config.has("parent")) mixin(zip, config.get("parent").getAsString());
        if (config.has("plugin")) {
            String plugin = config.get("plugin").getAsString().replace('.', '/');
            if (zip.getEntry(plugin + ".class") == null) errors.add("External Mixin plugin " + plugin);
        }
        String packageName = config.has("package") ? config.get("package").getAsString().replace('.', '/') + "/" : "";
        for (String group : List.of("mixins","client","server")) {
            if (!config.has(group)) continue;
            for (var child : config.getAsJsonArray(group)) {
                String owner = packageName + child.getAsString().replace('.', '/');
                if (zip.getEntry(owner + ".class") == null) errors.add("Missing Mixin " + owner);
            }
        }
        if (!config.has("refmap")) return;
        String refmap = config.get("refmap").getAsString();
        if (zip.getEntry(refmap) == null) {
            errors.add("Missing refmap " + refmap);
            return;
        }
        var refs = JsonParser.parseString(entry(zip, refmap)).getAsJsonObject();
        if (refs.has("mappings")) references(refs.getAsJsonObject("mappings"));
        if (refs.has("data") && refs.getAsJsonObject("data").has("searge"))
            references(refs.getAsJsonObject("data").getAsJsonObject("searge"));
        // 选择器逐个内联为目标命名空间，避免游戏再次应用原始 SRG 映射。
        config.remove("refmap");
        overlay.put(path, config.toString().getBytes(StandardCharsets.UTF_8));
        hidden.add(refmap);
    }
    private void references(JsonObject map) {
        for (var record : map.entrySet()) {
            var table = refmaps.computeIfAbsent(record.getKey().replace('.', '/'), k -> new HashMap<>());
            for (var e : record.getValue().getAsJsonObject().entrySet()) table.put(e.getKey(), e.getValue().getAsString());
        }
    }
    private void nested(ZipFile zip) throws IOException {
        var metadata = JsonParser.parseString(entry(zip, JIJ)).getAsJsonObject();
        JsonArray retained = new JsonArray();
        for (JsonElement row : metadata.getAsJsonArray("jars")) {
            var item = row.getAsJsonObject();
            var identifier = item.getAsJsonObject("identifier");
            String name = identifier.get("group").getAsString() + ":" + identifier.get("artifact").getAsString();
            String path = item.get("path").getAsString();
            if (!(path.startsWith("META-INF/jarjar/") || path.startsWith("META-INF/jars/")) || path.contains("..") || !path.endsWith(".jar") || zip.getEntry(path) == null) {
                errors.add("Missing or invalid nested dependency " + name); continue;
            }
            if (name.equals("io.github.llamalad7:mixinextras-forge")) {
                String range = item.getAsJsonObject("version").get("range").getAsString();
                try {
                    String supplied = com.llamalad7.mixinextras.MixinExtrasBootstrap.getVersion();
                    if (!Archive.accepts(range, supplied)) errors.add("MixinExtras " + range + " does not accept " + supplied);
                } catch (LinkageError missing) { errors.add("Cannot establish host MixinExtras version " + range); }
                hidden.add(path);
                continue;
            }
            boolean gameLib = false;
            try (var in = new ZipInputStream(zip.getInputStream(zip.getEntry(path)))) {
                int entries = 0;
                long remaining = 64L << 20;
                for (ZipEntry child; (child = in.getNextEntry()) != null;) {
                    if (++entries > 50000) throw new IOException("Too many nested entries");
                    String key = child.getName();
                    if (key.equals(Archive.FORGE) || key.equals(JIJ) || key.endsWith(".mixins.json")) { gameLib = true; break; }
                    byte[] content = in.readNBytes((int) Math.min(Archive.LIMIT + 1L, remaining + 1));
                    remaining -= content.length;
                    if (remaining < 0 || content.length > Archive.LIMIT) throw new IOException("Nested archive too large: " + name);
                    if (!key.endsWith(".class")) continue;
                    var data = new String(content, StandardCharsets.UTF_8);
                    if (data.contains("net/minecraftforge/") || data.contains("net/minecraft/")) { gameLib = true; break; }
                }
            }
            if (gameLib) errors.add("Nested game dependency " + name);
            else retained.add(row);
        }
        if (retained.isEmpty()) hidden.add(JIJ);
        else {
            metadata.add("jars", retained);
            overlay.put(JIJ, metadata.toString().getBytes(StandardCharsets.UTF_8));
        }
    }
}
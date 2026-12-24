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
    private String widgetFile=AT;
    private static final String JIJ = "META-INF/jarjar/metadata.json";
    private final Api api;
    private final Names names;
    private final Set<String> errors;
    final Map<String,byte[]> overlay = new LinkedHashMap<>();
    final Set<String> hidden = new HashSet<>();
    final Map<String,Map<String,String>> refmaps = new HashMap<>();
    private final Set<String> seenConfigs = new HashSet<>();
    boolean kotlinLoader;
    NestedArchives context;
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
        kotlinLoader = "kotlinforforge".equals(config.get("modLoader"));
        List<Config> rules = config.getOrElse("accessTransformers", List.<Config>of());
        if (!rules.isEmpty()) widgetFile=rules.getFirst().getOrElse("file",AT);
        if (rules.isEmpty() && zip.getEntry(AT) != null) access(zip, AT);
        for (Config rule : rules) access(zip, rule.getOrElse("file", AT));
        for (Config declaration : config.getOrElse("mixins", List.<Config>of()))
            mixin(zip, declaration.getOrElse("config", ""));
        if (zip.getEntry(JIJ) != null) nested(zip);
    }
    void allowWidgetOverride(String member) {
        if (!member.equals("render"+WidgetCalls.RENDER_DESC)) return;
        var owner=WidgetCalls.WIDGET;
        var type=api.type(owner);
        if (type==null || (type.entries().getOrDefault(member,0)&Opcodes.ACC_FINAL)==0) return;
        var methods=new HashMap<>(type.entries());
        methods.put(member,change(methods.get(member),"public-f"));
        api.add(owner,new Shape(type.flags(),type.parents(),methods));
        String previous=new String(overlay.getOrDefault(widgetFile,new byte[0]),StandardCharsets.UTF_8);
        String rule="public-f "+owner.replace('/','.')+" "+member+"\n";
        overlay.put(widgetFile,(previous+rule).getBytes(StandardCharsets.UTF_8));
        names.features.add("WidgetRender");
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
            // 旧选项页的列表已由新版选项基类声明，访问规则也必须落在字段声明类上。
            if (parts.length == 3 && parts[1].equals("net.minecraft.client.gui.screens.SimpleOptionsSubScreen")
                    && api.rename(parts[2]).equals("list")) parts[1] = "net.minecraft.client.gui.screens.options.OptionsSubScreen";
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
                if (owner.equals(LootCalls.BUILT) && member.equals("register"+LootCalls.REGISTER)) member="register"+LootCalls.NOW;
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
            boolean independent = !config.has("plugin");
            for (String section : List.of("mixins","client","server")) {
                if (!config.has(section)) continue;
                for (var child : config.getAsJsonArray(section)) {
                    var entry = zip.getEntry(packageName + child.getAsString().replace('.', '/') + ".class");
                    if (entry == null || !InjectionPoints.independent(Archive.bytes(zip,entry))) independent = false;
                }
            }
            if (!independent) errors.add("Missing refmap " + refmap);
            else {
                config.remove("refmap");
                overlay.put(path, config.toString().getBytes(StandardCharsets.UTF_8));
            }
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
        if (context == null) context = new NestedArchives.Session(
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir")), null).root();
        Set<String> paths = new HashSet<>();
        for (JsonElement row : metadata.getAsJsonArray("jars")) {
            var item = row.getAsJsonObject();
            var identifier = item.getAsJsonObject("identifier");
            String name = identifier.get("group").getAsString() + ":" + identifier.get("artifact").getAsString();
            String path = item.get("path").getAsString();
            if (!paths.add(path) || !(path.startsWith("META-INF/jarjar/") || path.startsWith("META-INF/jars/")) || path.contains("..") || !path.endsWith(".jar") || zip.getEntry(path) == null) {
                errors.add("Missing or invalid nested dependency " + name); continue;
            }
            if (name.equals("io.github.llamalad7:mixinextras-forge")) {
                String range = item.getAsJsonObject("version").get("range").getAsString();
                NestedArchives.require(overlay, range);
                hidden.add(path);
                continue;
            }
            var version = item.getAsJsonObject("version");
            try {
                if (context.process(zip, path, name, version.get("artifactVersion").getAsString(),
                        version.get("range").getAsString(), api, overlay)) retained.add(row);
                else hidden.add(path);
            } catch (IOException | RuntimeException ex) {
                errors.add("Nested dependency " + name + " (" + path + "): " + ex.getMessage());
                break;
            }
        }
        if (retained.isEmpty()) hidden.add(JIJ);
        else {
            metadata.add("jars", retained);
            overlay.put(JIJ, metadata.toString().getBytes(StandardCharsets.UTF_8));
        }
    }
}
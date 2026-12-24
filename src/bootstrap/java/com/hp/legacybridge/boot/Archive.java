package com.hp.legacybridge.boot;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import com.electronwill.nightconfig.toml.TomlWriter;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.jar.Manifest;
import java.util.zip.*;
import org.apache.maven.artifact.versioning.*;

/** 读取声明与资源，限制单条目内存使用。源文件始终只读。 */
public final class Archive {
    public static final String FORGE = "META-INF/mods.toml";
    public static final String NEO = "META-INF/neoforge.mods.toml";
    public static final String GAME = "1.20.1";
    public static final String LOADER = "47.4.23";
    public static final int LIMIT = 16 << 20;
    public record Input(Path file, List<String> ids, String version, String metadata, String module,
                        Set<String> blockers, List<String> dependencies) {
        public String label() { return String.join(",", ids); }
    }
    private Archive() {}
    public static byte[] bytes(ZipFile zip, ZipEntry entry) throws IOException {
        long declared = entry.getSize();
        if (declared < 0 || declared > LIMIT) throw new IOException("Invalid size for " + entry.getName());
        try (InputStream stream = zip.getInputStream(entry)) {
            byte[] data = stream.readNBytes((int) declared);
            if (data.length != declared || stream.read() != -1) throw new IOException("Truncated entry " + entry.getName());
            return data;
        }
    }
    public static String text(ZipFile zip, ZipEntry entry) throws IOException {
        String value = new String(bytes(zip, entry), StandardCharsets.UTF_8);
        return value.startsWith("\ufeff") ? value.substring(1) : value;
    }
    public static List<Path> jars(Path dir) throws IOException {
        try (var files = Files.list(dir)) {
            return files.filter(p -> Files.isRegularFile(p) && !p.getFileName().toString().startsWith(".")
                    && p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .map(p -> p.toAbsolutePath().normalize()).sorted().toList();
        }
    }
    public static boolean accepts(String range, String version) {
        if (range == null || range.isBlank() || range.equals("*")) return true;
        try {
            var parsed = VersionRange.createFromVersionSpec(range);
            return parsed.containsVersion(new DefaultArtifactVersion(version));
        } catch (InvalidVersionSpecificationException e) { return false; }
    }
    public static Input inspect(Path path) throws IOException {
        return inspect(path, null);
    }
    static Input inspect(Path path, String embeddedVersion) throws IOException {
        try (var zip = new ZipFile(path.toFile())) {
            if (zip.getEntry(NEO) != null || zip.getEntry(FORGE) == null) return null;
            Config doc = new TomlParser().parse(text(zip, zip.getEntry(FORGE)));
            String language = doc.getOrElse("modLoader", "");
            String loading = doc.getOrElse("loaderVersion", "");
            List<Config> mods = doc.getOrElse("mods", List.<Config>of());
            Set<String> problems = new TreeSet<>();
            var ids = new ArrayList<String>();
            var deps = new ArrayList<String>();
            boolean evidence = embeddedVersion != null || path.getFileName().toString().matches(".*(?<![0-9])1[.]20[.]1(?![0-9]).*") || loading.matches(".*\\b47\\b.*");
            boolean otherVersion = false;
            // 兼容将 1.20 与 1.20.1 合并发布的旧包。明确指向更新小版本的文件仍需原有强证据。
            boolean shared = !path.getFileName().toString().matches(".*(?<![0-9])1[.]20[.][2-9](?![0-9]).*");
            boolean series20 = false;
            Manifest manifest = new Manifest();
            var me = zip.getEntry("META-INF/MANIFEST.MF");
            if (me != null) manifest.read(new ByteArrayInputStream(bytes(zip, me)));
            var values = manifest.getMainAttributes();
            String jarVersion = Objects.requireNonNullElse(values.getValue("Implementation-Version"),
                    embeddedVersion == null ? "0.0NONE" : embeddedVersion);
            String version = jarVersion;
            for (Config mod : mods) {
                String id = mod.getOrElse("modId", "");
                if (!id.matches("[a-z][a-z0-9_]{1,63}") || Set.of("legacybridge", "neoforge", "forge", "minecraft").contains(id))
                    problems.add("Invalid or reserved ID " + id);
                if (ids.contains(id)) problems.add("Duplicate ID " + id);
                if (id.equals("kotlinforforge")) problems.add("Install Kotlin for Forge 5.x for NeoForge 1.21.1");
                if (id.equals("cloth_config")) problems.add("Install Cloth Config API for NeoForge 1.21.1 instead of translating the Forge runtime");
                if (id.equals("bookshelf")) problems.add("Install Bookshelf for NeoForge 1.21.1 instead of translating the Forge runtime");
                if (id.equals("puzzleslib")) problems.add("Install Puzzles Lib for NeoForge 1.21.1 instead of translating the Forge runtime");
                if (id.equals("balm")) problems.add("Install Balm for NeoForge 1.21.1 instead of translating the Forge runtime");
                if (id.equals("architectury")) problems.add("Install Architectury API for NeoForge 1.21.1 instead of translating the Forge runtime");
                if (id.equals("jei")) problems.add("Install JEI for NeoForge 1.21.1 instead of translating the Forge JEI runtime");
                if (id.equals("geckolib")) problems.add("Install GeckoLib for NeoForge 1.21.1 instead of translating the Forge GeckoLib runtime");
                if (id.equals("curios")) problems.add("Install Curios for NeoForge 1.21.1 instead of translating the Forge Curios runtime");
                if (id.equals("jade")) problems.add("Install Jade for NeoForge 1.21.1 instead of translating the Forge Jade runtime");
                ids.add(id);
                String declared = mod.getOrElse("version", jarVersion).replace("$" + "{file.jarVersion}", jarVersion);
                // 官方 11.x 文件名不包含游戏版本，且只声明 Forge 45 下限。识别原包后给出明确的替换提示。
                if (shared && id.equals("cloth_config") && declared.startsWith("11.")
                        && zip.getEntry("me/shedaniel/autoconfig/util/forge/UtilsImpl.class") != null
                        && zip.getEntry("me/shedaniel/clothconfig2/api/ConfigBuilder.class") != null) evidence = true;
                mod.set("version", declared);
                if (ids.size() == 1) version = declared;
                List<Config> requirements = doc.getOrElse(List.of("dependencies", id), List.<Config>of());
                for (Config dep : requirements) {
                    String name = dep.getOrElse("modId", "");
                    String range = dep.getOrElse("versionRange", "");
                    boolean required = dep.getOrElse("mandatory", true);
                    // 只调整明确接受已核对的旧 API 且排斥目标版本的范围。保留依赖的必要性、顺序和物理端。
                    if (name.equals("kotlinforforge") && !accepts(range, "5.12.0") && accepts(range, "4.12.0")) {
                        range = "[5.12.0,6)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("cloth_config") && !accepts(range, "15.0.140") && accepts(range, "11.1.136")) {
                        range = "[15.0.140,16)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("bookshelf") && !accepts(range, "21.1.81") && accepts(range, "20.2.15")) {
                        range = "[21.1.81,22)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("puzzleslib") && !accepts(range, "21.1.66") && accepts(range, "8.1.33")) {
                        range = "[21.1.66,22)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("balm") && !accepts(range, "21.0.68") && accepts(range, "7.3.38")) {
                        range = "[21.0.67,22)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("architectury") && !accepts(range, "13.0.12") && accepts(range, "9.2.14")) {
                        range = "[13.0.12,14)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("jei") && !accepts(range, "19.51.0.418")
                            && (accepts(range, "15.20.0.134") || accepts(range, "15.74.0.228"))) {
                        range = "[19.51.0.418,20)";
                        dep.set("versionRange", range);
                    }
                    if (name.equals("jade") && !accepts(range,"15.10.6") && accepts(range,"11.13.2")) {
                        range = "[15.10.6,16)";
                        dep.set("versionRange",range);
                    }
                    if (name.equals("curios") && !accepts(range,"9.6.1+1.21.1") && accepts(range,"5.14.1+1.20.1")) {
                        range = "[9.6.1,10)";
                        dep.set("versionRange",range);
                    }
                    if (name.equals("geckolib") && !accepts(range,"4.9.3") && !accepts(range,"4.9.4")
                            && (accepts(range,"4.8.3") || accepts(range,"4.8.6"))) {
                        range = "[4.9.3,5)";
                        dep.set("versionRange",range);
                    }
                    dep.remove("mandatory");
                    if (!dep.contains("type")) dep.set("type", required ? "required" : "optional");
                    if (name.equals("minecraft")) {
                        otherVersion |= !accepts(range, GAME);
                        series20 |= range.trim().matches("^[\\[(]?1[.]20(?:[.]0)?(?:[,\\])].*|$)");
                        evidence |= range.matches(".*\\b1\\.20\\.1\\b.*");
                        dep.set("versionRange", "[1.21.1,)");
                    } else if (name.equals("forge")) {
                        evidence |= range.matches(".*\\b47\\b.*");
                        if (!accepts(range, LOADER)) problems.add("Forge " + range + " does not accept " + LOADER);
                        dep.set("modId", "neoforge");
                        dep.set("versionRange", "[21.1,)");
                    } else if (required) {
                        deps.add(name + " " + range + " " + dep.getOrElse("side", "BOTH"));
                    }
                }
            }
            if (otherVersion || !(evidence || shared && series20) || ids.isEmpty()) return null;
            if (language.equals("kotlinforforge")) {
                // 语言版本由 Kotlin 加载器提供，不能拿 Forge 47 的版本号校验。
                if (!accepts(loading, "4.12.0")) problems.add("Kotlin for Forge language range " + loading);
                doc.set("loaderVersion", "[5,6)");
            } else {
                if (!Set.of("javafml", "lowcodefml").contains(language)) problems.add("Language provider " + language);
                if (!accepts(loading, LOADER)) problems.add("Language range " + loading);
                doc.set("loaderVersion", "[4,)");
            }
            if (values.getValue("MixinConfigs") != null) {
                List<Config> list = new ArrayList<>(doc.getOrElse("mixins", List.<Config>of()));
                for (String entry : values.getValue("MixinConfigs").split(",")) {
                    String resource = entry.trim();
                    if (resource.isEmpty() || list.stream().anyMatch(x -> resource.equals(x.get("config")))) continue;
                    var config = doc.createSubConfig();
                    config.set("config", resource);
                    list.add(config);
                }
                if (!list.isEmpty()) doc.set("mixins", list);
            }
            if (values.getValue("FMLCorePlugin") != null) problems.add("Core plugin");
            if (zip.getEntry("META-INF/coremods.json") != null) problems.add("Coremod");
            if (zip.getEntry("module-info.class") != null) problems.add("Module descriptor");
            if ("true".equalsIgnoreCase(values.getValue("Multi-Release"))) problems.add("Multi-release archive");
            return new Input(path, List.copyOf(ids), version, new TomlWriter().writeToString(doc),
                    values.getValue("Automatic-Module-Name"), problems, List.copyOf(deps));
        }
    }
    public static void validate(ZipFile zip, Set<String> issues) throws IOException {
        if (zip.size() > 200000) throw new IOException("Too many archive entries");
        Set<String> names = new HashSet<>();
        long bytes = 0;
        for (Enumeration<? extends ZipEntry> it = zip.entries(); it.hasMoreElements();) {
            var entry = it.nextElement();
            String name = entry.getName();
            if (name.isBlank() || name.startsWith("/") || name.indexOf('\\') >= 0 || name.indexOf(':') >= 0
                    || name.contains("//") || ("/" + name + "/").contains("/../") || ("/" + name + "/").contains("/./"))
                throw new IOException("Invalid archive path: " + name);
            if (!names.add(name)) throw new IOException("Repeated archive path: " + name);
            if (entry.isDirectory()) continue;
            if (name.startsWith("META-INF/services/") && !name.endsWith(".txt")) {
                String service = name.substring(18);
                String type = service.replace('.','/');
                boolean local = zip.getEntry(type + ".class") != null && !Api.tracked(type)
                        && !type.startsWith("cpw/") && !type.startsWith("org/spongepowered/") && !type.startsWith("java/");
                if (local) {
                    for (var row : text(zip,entry).split("\\R")) {
                        String implementation = row.split("#",2)[0].trim();
                        if (!implementation.isEmpty() && zip.getEntry(implementation.replace('.','/') + ".class") == null) local = false;
                    }
                }
                if (!local) issues.add("Service " + service);
            }
            if (name.endsWith(".class")) {
                if (Api.tracked(name) || name.startsWith("java/") || name.startsWith("org/objectweb/asm/"))
                    issues.add("Embedded platform classes: " + name.split("/")[0]);
                bytes += entry.getSize();
            } else if (name.startsWith("data/") && name.endsWith(".json")) bytes += entry.getSize();
            if (bytes > (256L << 20)) throw new IOException("Class and JSON data exceed per-mod budget");
        }
    }
}

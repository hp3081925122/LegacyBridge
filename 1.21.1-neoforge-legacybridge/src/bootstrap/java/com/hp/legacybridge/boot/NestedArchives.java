package com.hp.legacybridge.boot;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;
import org.apache.maven.artifact.versioning.*;

/** 只转换嵌套包内容，坐标、范围和依赖树交给加载器原有的 JarJar 选择器。 */
final class NestedArchives {
    private static final String META = "META-INF/jarjar/metadata.json";
    private static final String REQUEST = "META-INF/legacybridge/required-mixinextras.txt";
    private static final int MAX_DEPTH = 6;
    private static final int MAX_BYTES = 128 << 20;

    static final class Session {
        final Path dir;
        final NativeArchives installed;
        final Map<String, Result> cache = new HashMap<>();
        int cachedBytes;

        Session(Path dir, Path mods) {
            this.dir = dir;
            this.installed = new NativeArchives(mods);
        }
        NestedArchives root() { return new NestedArchives(this, new Budget(), 0); }
    }
    private static final class Budget {
        int entries;
        long bytes;
        void charge(long size) throws IOException {
            if (size < 0 || size > Archive.LIMIT || (bytes += size) > MAX_BYTES)
                throw new IOException("Nested archive exceeds size budget");
        }
    }
    private record Result(byte[] data, Set<String> ids, Set<String> features, String requirement) {}
    private final Session session;
    private final Budget budget;
    private final int depth;
    final List<String> report = new ArrayList<>();
    final Set<String> ids = new TreeSet<>();
    Set<String> features = new TreeSet<>();
    Api base;

    private NestedArchives(Session session, Budget budget, int depth) {
        this.session = session;
        this.budget = budget;
        this.depth = depth;
    }

    boolean process(ZipFile outer, String path, String name, String version, String range,
                    Api api, Map<String, byte[]> overlay) throws IOException {
        if (depth >= MAX_DEPTH || ++budget.entries > 128) throw new IOException("Nested archive depth or count exceeded");
        if (version.isBlank() || version.chars().anyMatch(Character::isISOControl))
            throw new IOException("Invalid artifact version");
        var entry = outer.getEntry(path);
        budget.charge(entry.getSize());
        byte[] raw = Archive.bytes(outer, entry);
        String key = digest(raw) + ":" + version;
        Path file = Files.createTempFile(session.dir, "jij-", ".jar");
        try {
            Files.write(file, raw);
            try (var zip = new ZipFile(file.toFile())) {
                if (zip.size() > 50000) throw new IOException("Too many nested entries");
                for (var it = zip.entries(); it.hasMoreElements();) budget.charge(it.nextElement().getSize());
                boolean mod = zip.getEntry(Archive.FORGE) != null;
                boolean leaf = zip.getEntry(META) == null;
                if (zip.getEntry(Archive.NEO) != null || !mod && leaf && !gameLibrary(zip)) {
                    report.add("KEEP " + name + " " + version);
                    return true;
                }
                var input = mod ? Archive.inspect(file, version) : library(zip, file, version);
                if (input == null) throw new IOException("Not a compatible Forge " + Archive.GAME + " archive");
                if (mod && session.installed.use(input, zip, range, api)) {
                    report.add("NATIVE " + name + " " + input.label());
                    return false;
                }
                // 只有叶子包能复用。每次仍核对根包预算以及当前依赖边的版本范围。
                Result result = leaf ? session.cache.get(key) : null;
                boolean hit = result != null;
                if (!hit) {
                    result = convert(input, zip, base == null ? api : base);
                    if (leaf && session.cachedBytes + result.data.length <= (32 << 20) && session.cache.size() < 256) {
                        session.cache.put(key, result);
                        session.cachedBytes += result.data.length;
                    }
                }
                if (result.requirement != null) require(overlay, result.requirement);
                ids.addAll(result.ids);
                features.addAll(result.features);
                overlay.put(path, result.data);
                report.add((hit ? "REUSE " : "CONVERT ") + name + " " + version + " " + result.ids);
                return true;
            }
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private Result convert(Archive.Input input, ZipFile source, Api api) throws IOException {
        var child = new NestedArchives(session, budget, depth + 1);
        var stage = Stage.build(input, api, session.dir, child);
        report.addAll(child.report);
        if (!stage.errors().isEmpty()) {
            throw new IOException(stage.errors().size() + " issue(s): " +
                    String.join(" | ", stage.errors().stream().limit(5).toList()));
        }
        try (var rewritten = new ZipFile(stage.overlay().toFile())) {
            var request = rewritten.getEntry(REQUEST);
            String range = request == null ? null : Archive.text(rewritten, request);
            child.ids.addAll(input.ids());
            return new Result(merge(source, rewritten, stage.replaced()), Set.copyOf(child.ids),
                    Set.copyOf(child.features), range);
        } finally {
            Files.deleteIfExists(stage.overlay());
        }
    }

    // 子包必须是可独立打开的完整文件。沿用顶层视图的过滤规则，避免旧签名、旧代码和被隐藏的路径重新出现。
    private static byte[] merge(ZipFile original, ZipFile changes, Set<String> replaced) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new JarOutputStream(bytes)) {
            out.setLevel(Deflater.BEST_SPEED);
            for (var zip : List.of(changes, original)) {
                for (var it = zip.entries(); it.hasMoreElements();) {
                    var entry = it.nextElement();
                    String name = entry.getName();
                    if (entry.isDirectory() || zip == original &&
                            (!Stage.keep(name, replaced) || changes.getEntry(name) != null)) continue;
                    var dest = new JarEntry(name);
                    dest.setTime(0);
                    out.putNextEntry(dest);
                    out.write(Archive.bytes(zip, entry));
                    out.closeEntry();
                    if (bytes.size() > Archive.LIMIT) throw new IOException("Translated dependency too large");
                }
            }
        }
        if (bytes.size() > Archive.LIMIT) throw new IOException("Translated dependency too large");
        return bytes.toByteArray();
    }

    private static boolean gameLibrary(ZipFile zip) throws IOException {
        for (var it = zip.entries(); it.hasMoreElements();) {
            var e = it.nextElement();
            String path = e.getName();
            if (path.endsWith(".mixins.json") || path.equals("META-INF/accesstransformer.cfg")
                    || path.equals("META-INF/coremods.json")) return true;
            if (!path.endsWith(".class")) continue;
            String data = new String(Archive.bytes(zip, e), StandardCharsets.ISO_8859_1);
            if (data.contains(Api.FG) || data.contains(Api.MC)) return true;
        }
        return false;
    }

    static Attributes attributes(ZipFile zip) throws IOException {
        var entry = zip.getEntry(JarFile.MANIFEST_NAME);
        return entry == null ? new Attributes() :
                new Manifest(new ByteArrayInputStream(Archive.bytes(zip, entry))).getMainAttributes();
    }

    private static Archive.Input library(ZipFile zip, Path file, String version) throws IOException {
        var attrs = attributes(zip);
        if (attrs.getValue("FMLCorePlugin") != null || zip.getEntry("META-INF/coremods.json") != null
                || zip.getEntry("module-info.class") != null || "true".equalsIgnoreCase(attrs.getValue("Multi-Release"))
                || attrs.getValue("MixinConfigs") != null || zip.getEntry("META-INF/accesstransformer.cfg") != null
                || zip.stream().anyMatch(e -> e.getName().endsWith(".mixins.json")))
            throw new IOException("Unsupported game library metadata");
        return new Archive.Input(file, List.of(), Objects.requireNonNullElse(attrs.getValue("Implementation-Version"), version),
                "", attrs.getValue("Automatic-Module-Name"), Set.of(), List.of());
    }

    static void require(Map<String, byte[]> overlay, String range) throws IOException {
        var previous = overlay.get(REQUEST);
        if (previous != null) {
            try {
                var first = VersionRange.createFromVersionSpec(new String(previous, StandardCharsets.UTF_8));
                var common = first.restrict(VersionRange.createFromVersionSpec(range));
                if (!common.hasRestrictions()) throw new IOException("Incompatible nested MixinExtras requirements");
                range = common.toString();
            } catch (InvalidVersionSpecificationException ex) {
                throw new IOException("Invalid MixinExtras version range", ex);
            }
        }
        overlay.put(REQUEST, range.getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

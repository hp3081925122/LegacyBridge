package com.hp.legacybridge.boot;

import cpw.mods.jarhandling.JarContents;
import cpw.mods.jarhandling.JarContentsBuilder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.zip.*;

/** 视图只落盘转换过的代码和数据，纹理、模型、音效等原始资源从玩家的输入包直接读取。 */
public final class Stage {
    public record Result(Archive.Input input, Path overlay, int classes, int resources,
                         Set<String> errors, Map<String,String> locations, Set<String> replaced, Set<String> features) {
        public JarContents open() {
            if (!errors.isEmpty() || overlay == null) throw new IllegalStateException("Rejected " + input.label());
            return new JarContentsBuilder().paths(input.file(), overlay).pathFilter((path, source) -> {
                if (source.equals(overlay)) return true;
                String name = path.startsWith("/") ? path.substring(1) : path;
                return keep(name, replaced);
            }).build();
        }
    }
    private Stage() {}
    static boolean keep(String name, Set<String> replaced) {
        if (name.endsWith("/")) return true;
        if (name.equals(Archive.FORGE) || name.endsWith(".class") || replaced.contains(name)) return false;
        if (name.startsWith("META-INF/")) {
            var upper = name.toUpperCase(Locale.ROOT);
            return !upper.equals("META-INF/MANIFEST.MF") && !upper.endsWith(".SF") && !upper.endsWith(".RSA")
                    && !upper.endsWith(".DSA") && !upper.endsWith(".EC");
        }
        return true;
    }
    /** 离线审计与实际制作加载视图共用同一套资源检查。 */
    public static void verifyResources(ZipFile zip,Translator tr,Set<String> errors) throws IOException {
        collectData(zip,tr,new HashMap<>(),new HashSet<>(),errors);
    }
    private static int collectData(ZipFile zip,Translator tr,Map<String,byte[]> rewritten,Set<String> replaced,
                                   Set<String> errors) throws IOException {
        rewritten.putAll(tr.resources());
        int count = tr.resources().size();
        for (var entries = zip.entries(); entries.hasMoreElements();) {
            ZipEntry e = entries.nextElement();
            String path = e.getName();
            if (e.isDirectory() || !path.startsWith("data/") && !Resources.candidate(path)) continue;
            String dest = Resources.path(path);
            byte[] data = null;
            if (Resources.candidate(path)) data = Resources.convert(dest, Archive.text(zip, e), errors);
            if (data == null && path.equals(dest)) continue;
            if (!dest.equals(path) && zip.getEntry(dest) != null || rewritten.containsKey(dest)) {
                errors.add("Duplicate remapped data " + dest);
                continue;
            }
            replaced.add(path);
            rewritten.put(dest, data == null ? Archive.bytes(zip, e) : data);
            count++;
        }
        return count;
    }
    public static Result build(Archive.Input input, Api base, Path dir) throws IOException {
        return build(input, base, dir, new NestedArchives.Session(dir, null).root());
    }
    static Result build(Archive.Input input, Api base, Path dir, NestedArchives context) throws IOException {
        Set<String> errors = new TreeSet<>(input.blockers());
        var tr = new Translator(base, errors);
        tr.nested(context);
        context.base = base;
        Set<String> replaced = new HashSet<>();
        if (!errors.isEmpty()) return new Result(input, null, 0, 0, errors, tr.locations(), replaced, tr.features());
        try (var zip = new ZipFile(input.file().toFile())) {
            Archive.validate(zip, errors);
            tr.inspect(input, zip);
            replaced.addAll(tr.hidden());
            replaced.addAll(tr.resources().keySet());
            if (!errors.isEmpty()) return new Result(input, null, 0, 0, errors, tr.locations(), replaced, tr.features());
            var classes = zip.stream().filter(e -> e.getName().endsWith(".class")).toList();
            for (var e : classes) tr.declare(e.getName(), Archive.bytes(zip, e));
            Map<String,byte[]> rewritten = new LinkedHashMap<>();
            for (var e : classes) rewritten.put(e.getName(), tr.translate(Archive.bytes(zip, e)));
            for (var code : rewritten.values()) tr.check(code);
            tr.finish();
            if (!errors.isEmpty()) return new Result(input, null, tr.rewritten(), 0, errors, tr.locations(), replaced, tr.features());
            int count = collectData(zip,tr,rewritten,replaced,errors);
            if (!errors.isEmpty()) return new Result(input, null, tr.rewritten(), count, errors, tr.locations(), replaced, tr.features());
            boolean library = input.ids().isEmpty();
            if (!library) rewritten.put(Archive.NEO, input.metadata().getBytes(StandardCharsets.UTF_8));
            if (!library && zip.getEntry("pack.mcmeta") == null) rewritten.put("pack.mcmeta", (
                    "{\"pack\":{\"pack_format\":34,\"supported_formats\":[34,48],\"description\":\"" + input.label() + "\"}}")
                    .getBytes(StandardCharsets.UTF_8));
            Manifest manifest = new Manifest();
            var attr = manifest.getMainAttributes();
            attr.put(Attributes.Name.MANIFEST_VERSION, "1.0");
            attr.put(Attributes.Name.IMPLEMENTATION_VERSION, input.version());
            if (library) attr.putValue("FMLModType", "GAMELIBRARY");
            if (input.module() != null) attr.putValue("Automatic-Module-Name", input.module());
            else if (!library) attr.putValue("Automatic-Module-Name", "legacybridge.input." + input.ids().getFirst());
            Path out = Files.createTempFile(dir, "translated-", ".jar").toAbsolutePath().normalize();
            out.toFile().deleteOnExit();
            try (var target = new JarOutputStream(new BufferedOutputStream(Files.newOutputStream(out)), manifest)) {
                target.setLevel(Deflater.BEST_SPEED);
                for (var pair : rewritten.entrySet()) {
                    var entry = new JarEntry(pair.getKey());
                    entry.setTime(0);
                    target.putNextEntry(entry);
                    target.write(pair.getValue());
                    target.closeEntry();
                }
            }
            return new Result(input, out, tr.rewritten(), count, errors, tr.locations(), replaced, tr.features());
        }
    }
}
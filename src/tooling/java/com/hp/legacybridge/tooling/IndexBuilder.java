package com.hp.legacybridge.tooling;

import com.hp.legacybridge.boot.Api;
import com.hp.legacybridge.boot.ClothConfigTypes;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;

/** 从本机提取接口与注入点。非公开的旧符号仅在目标签名仍然存在时建立关联，不包含字节码。 */
public final class IndexBuilder {
    public static void main(String[] args) throws IOException {
        var index = new Api();
        for (int i = 3; i < args.length; i++) {
            Path p = Path.of(args[i]);
            if (Files.isDirectory(p)) {
                try (var walk = Files.walk(p)) {
                    for (Path c : walk.filter(e -> e.toString().endsWith(".class")).toList()) {
                        index.addClass(Files.readAllBytes(c), false);
                    }
                }
            } else if (p.toString().endsWith(".jar")) {
                try (JarFile source = new JarFile(p.toFile(), false)) {
                    for (var entry : Collections.list(source.entries())) {
                        if (!entry.getName().endsWith(".class")) continue;
                        // 旧渲染器继承的游戏方法和桥接方法需要沿原生父类查找。
                        if (!Api.tracked(entry.getName()) && !entry.getName().startsWith("software/bernie/geckolib/")
                                && !entry.getName().startsWith("net/darkhax/bookshelf/")
                                && !entry.getName().startsWith("fuzs/puzzleslib/")
                                && !entry.getName().startsWith("net/blay09/mods/balm/")
                                && !entry.getName().startsWith("dev/architectury/")
                                && !ClothConfigTypes.indexed(entry.getName())) continue;
                        try (var in = source.getInputStream(entry)) {
                            var reader = new ClassReader(in);
                            index.add(reader.getClassName(), Api.describe(reader, true));
                        }
                    }
                }
            }
        }
        String owner = null;
        Api.Shape old = null;
        try (var zip = new JarFile(args[1], false);
             var lines = Files.newBufferedReader(Path.of(args[0]))) {
            String line;
            while ((line = lines.readLine()) != null) {
                if (!line.startsWith("\t")) {
                    owner = line.split(" ")[0];
                    var entry = zip.getJarEntry(owner + ".class");
                    old = null;
                    if (entry != null) try (var in = zip.getInputStream(entry)) {
                        old = Api.describe(new ClassReader(in), true);
                    }
                    continue;
                }
                if (old == null || (!line.startsWith("\tm_") && !line.startsWith("\tf_"))) continue;
                String[] parts = line.trim().split("\\s+");
                String name = parts[parts.length - 1];
                if (parts.length == 3 && parts[1].startsWith("(")) {
                    String key = name + parts[1];
                    Integer flags = old.entries().get(key);
                    if (flags == null) continue;
                    if ((flags & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) == 0 && index.link(owner, name, parts[1]) == null) continue;
                    if ((flags & (Opcodes.ACC_FINAL | Opcodes.ACC_STATIC)) == 0 && index.link(owner, name, parts[1]) == null)
                        index.addOverride(parts[0] + parts[1], owner);
                } else {
                    String fieldName = name + ":";
                    boolean match = false;
                    for (var member : old.entries().entrySet()) {
                        if (!member.getKey().startsWith(fieldName)) continue;
                        if ((member.getValue() & (Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED)) != 0
                                || index.link(owner, name, member.getKey().substring(fieldName.length())) != null) match = true;
                    }
                    // 私有字段的类型若发生迁移，访问转换器仍须解析同一字段名；描述符在链接时逐项验证。
                    var target = index.type(owner);
                    if (!match && (target == null || target.entries().keySet().stream().noneMatch(k -> k.startsWith(fieldName)))) continue;
                }
                index.addName(parts[0], name);
            }
        }
        if (index.type("net/minecraft/world/item/Item") == null || index.aliases() < 20000
                || index.type("net/neoforged/neoforge/registries/DeferredHolder") == null)
            throw new IOException("Incomplete compatibility inputs " + index.size() + " / " + index.aliases());
        Path dest = Path.of(args[2]);
        Files.createDirectories(dest.getParent());
        try (var out = Files.newOutputStream(dest)) { index.write(out); }
        System.out.printf(Locale.ROOT, "LegacyBridge: indexed %,d target types and %,d legacy API aliases%n", index.size(), index.aliases());
    }
}
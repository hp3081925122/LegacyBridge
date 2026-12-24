package com.hp.legacybridge.boot;

import com.electronwill.nightconfig.core.Config;
import com.electronwill.nightconfig.toml.TomlParser;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;

import static org.objectweb.asm.Opcodes.*;

/** 顶层已有原生前置时，必须同时满足模组集合、依赖范围和旧公开接口，才能移除内置副本。 */
final class NativeArchives {
    private record Candidate(Path path, String version) {}
    private final Path mods;
    private final Map<String, List<Candidate>> candidates = new HashMap<>();
    private boolean indexed;

    NativeArchives(Path mods) { this.mods = mods; }

    private void index() throws IOException {
        for (var file : Archive.jars(mods)) {
            try (var zip = new ZipFile(file.toFile())) {
                var toml = zip.getEntry(Archive.NEO);
                if (toml == null) continue;
                var config = new TomlParser().parse(Archive.text(zip, toml));
                var jarVersion = NestedArchives.attributes(zip).getValue("Implementation-Version");
                for (var mod : config.getOrElse("mods", List.<Config>of())) {
                    String id = mod.getOrElse("modId", "");
                    String version = mod.getOrElse("version", "").replace("$" + "{file.jarVersion}",
                            Objects.requireNonNullElse(jarVersion, ""));
                    candidates.computeIfAbsent(id, ignored -> new ArrayList<>()).add(new Candidate(file, version));
                }
            } catch (IOException | RuntimeException ignored) {
                // 其他文件的解析错误由原生发现流程报告，不把未知文件当作可替代的前置。
            }
        }
        indexed = true;
    }

    boolean use(Archive.Input input, ZipFile embedded, String range, Api api) throws IOException {
        if (mods == null) return false;
        if (!indexed) index();
        if (input.ids().stream().noneMatch(candidates::containsKey)) return false;
        Path source = null;
        for (String id : input.ids()) {
            var options = candidates.getOrDefault(id, List.of());
            if (options.size() != 1) throw new IOException("Expected one native provider for " + id);
            var provider = options.getFirst();
            if (source != null && !source.equals(provider.path)) throw new IOException("Split native provider " + input.label());
            if (id.equals("bookshelf") && input.ids().size() == 1 && Archive.accepts("[20,21)", input.version())
                    && Archive.accepts(range, input.version()) && Archive.accepts("[21.1.81,22)", provider.version)) {
                BookshelfCalls.verifyProvider(embedded,provider.path);
                return true;
            }
            if (id.equals("puzzleslib") && input.ids().size() == 1 && Archive.accepts("[8,9)", input.version())
                    && Archive.accepts(range, input.version()) && Archive.accepts("[21.1.66,22)", provider.version)) {
                PuzzlesCalls.verifyProvider(embedded,provider.path);
                return true;
            }
            if (id.equals("balm") && input.ids().size() == 1 && Archive.accepts("[7,8)", input.version())
                    && Archive.accepts(range, input.version()) && Archive.accepts("[21.0.67,22)", provider.version)) {
                BalmCalls.verifyProvider(embedded,provider.path);
                return true;
            }
            if (id.equals("cloth_config") && input.ids().size() == 1 && Archive.accepts("[11,12)", input.version())
                    && Archive.accepts(range, input.version()) && Archive.accepts("[15.0.140,16)", provider.version)) {
                ClothConfigTypes.verifyProvider(embedded, provider.path);
                return true;
            }
            // 9 系列调用方经桥接后使用 13 系列。两代的内部实现和事件接口不再逐成员等价。
            if (id.equals("architectury") && input.ids().size() == 1 && Archive.accepts("[9,10)", input.version())
                    && Archive.accepts(range, input.version()) && Archive.accepts("[13.0.12,14)", provider.version)) {
                ArchitecturyCalls.verifyProvider(embedded, provider.path);
                return true;
            }
            if (provider.version.isBlank() || !Archive.accepts(range, provider.version))
                throw new IOException("Native " + id + " " + provider.version + " outside " + range);
            source = provider.path;
        }
        try (var installed = new ZipFile(source.toFile())) {
            verify(embedded, installed, api);
        }
        return true;
    }

    private static void verify(ZipFile embedded, ZipFile installed, Api api) throws IOException {
        var mapper = new IntegrationNames(new Names(api));
        Set<String> issues = new TreeSet<>();
        for (var it = embedded.entries(); it.hasMoreElements();) {
            var entry = it.nextElement();
            if (!entry.getName().endsWith(".class")) continue;
            byte[] code = Archive.bytes(embedded, entry);
            var old = new ClassReader(code);
            if ((old.getAccess() & ACC_PUBLIC) == 0) continue;
            mapper.begin(code);
            String name = mapper.mapType(old.getClassName());
            var target = installed.getEntry(name + ".class");
            if (target == null) throw new IOException("Native provider lacks " + name);
            var before = Api.describe(old, false, mapper, issues);
            var reader = new ClassReader(Archive.bytes(installed, target));
            var after = Api.describe(reader, false);
            if (!name.equals(reader.getClassName()) || !compatible(before.flags(), after.flags())
                    || !after.parents().containsAll(before.parents()) || !issues.isEmpty())
                throw new IOException("Native type mismatch " + name);
            for (var member : before.entries().entrySet()) {
                Integer flags = after.entries().get(member.getKey());
                if (flags == null || !compatible(member.getValue(), flags))
                    throw new IOException("Native member mismatch " + name + "." + member.getKey());
            }
        }
    }

    private static boolean compatible(int old, int current) {
        return ((old ^ current) & (ACC_STATIC | ACC_INTERFACE)) == 0
                && (old & ACC_PUBLIC & ~current) == 0
                && (current & (ACC_FINAL | ACC_ABSTRACT) & ~old) == 0;
    }
}

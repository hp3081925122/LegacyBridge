package com.hp.legacybridge.tooling;

import com.hp.legacybridge.boot.*;
import com.electronwill.nightconfig.toml.TomlParser;
import cpw.mods.jarhandling.SecureJar;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** 机械检查生成视图。验证类文件入口、栈、包声明、数据迁移和资源原样读取。 */
public final class VerifyView {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        Files.createDirectories(dir);
        Api api = Api.read();
        for (int i = 1; i < args.length; i++) {
            Path jar = Path.of(args[i]).toAbsolutePath().normalize();
            byte[] before = digest(jar);
            var info = Objects.requireNonNull(Archive.inspect(jar), "No legacy metadata " + jar);
            var stage = Stage.build(info, api, dir);
            if (!stage.features().isEmpty()) System.out.println("Hooks "+stage.features());
            if (!stage.errors().isEmpty()) throw new IOException("Rejected " + info.label() + " " + stage.errors().stream().limit(12).toList());
            var union = SecureJar.from(stage.open());
            try (var source = new ZipFile(jar.toFile()); var generated = new ZipFile(stage.overlay().toFile())) {
                System.out.println("View " + info.label() + " " + union.name() + " " + union.getPrimaryPath());
                if (Files.exists(union.getPath(Archive.FORGE)) || !Files.exists(union.getPath(Archive.NEO)))
                    throw new IOException("Unexpected metadata paths");
                new TomlParser().parse(Files.readString(union.getPath(Archive.NEO)));
                int classes = 0, data = 0, assets = 0;
                for (var e : Collections.list(source.entries())) {
                    String name = e.getName();
                    if (e.isDirectory() || name.startsWith("META-INF/")) continue;
                    if (stage.replaced().contains(name) && !name.startsWith("data/") && generated.getEntry(name) == null) {
                        if (Files.exists(union.getPath(name))) throw new IOException("Hidden entry exposed " + name);
                        continue;
                    }
                    String output = Resources.path(name);
                    Path file = union.getPath(output);
                    if (!Files.isRegularFile(file)) throw new IOException("Missing " + output + " in view");
                    if (!output.equals(name) && Files.exists(union.getPath(name))) throw new IOException("Legacy path leaked " + name);
                    if (name.endsWith(".class")) {
                        byte[] bytes = Files.readAllBytes(file);
                        if (!Arrays.equals(bytes, Archive.bytes(generated, generated.getEntry(output)))) throw new IOException("Old class visible " + name);
                        var node = new ClassNode();
                        new ClassReader(bytes).accept(node, ClassReader.SKIP_DEBUG);
                        for (var method : node.methods) {
                            if ((method.access & (Opcodes.ACC_NATIVE | Opcodes.ACC_ABSTRACT)) != 0) continue;
                            try { new Analyzer<>(new BasicVerifier()).analyze(node.name, method); }
                            catch (AnalyzerException ex) { throw new IOException(node.name + "." + method.name + method.desc, ex); }
                        }
                        classes++;
                    } else if (name.startsWith("data/")) data++;
                    else if (name.startsWith("assets/") && generated.getEntry(output) == null) {
                        try (var original = source.getInputStream(e); var resolved = Files.newInputStream(file)) {
                            if (!Arrays.equals(original.readAllBytes(), resolved.readAllBytes())) throw new IOException("Resource mismatch " + name);
                        }
                        assets++;
                    }
                }
                if (classes != stage.classes()) throw new IOException("Incorrect class count");
                System.out.printf("Verified classes=%d data=%d originalAssets=%d%n", classes, data, assets);
            } finally { union.close(); }
            if (!Arrays.equals(before, digest(jar))) throw new IOException("Input changed " + jar);
        }
    }
    private static byte[] digest(Path file) throws Exception {
        var d = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(file)) {
            byte[] block = new byte[65536];
            for (int n; (n = in.read(block)) != -1;) d.update(block, 0, n);
        }
        return d.digest();
    }
}
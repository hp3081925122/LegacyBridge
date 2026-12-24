package com.hp.legacybridge.tooling;

import com.hp.legacybridge.boot.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** 离线检查，完全不运行样本。输出保留所有拒绝原因和第一个调用点。 */
public final class Audit {
    private static String clean(Object value) { return value.toString().replace('\t', ' ').replace('\n', ' ').replace('\r', ' '); }
    private static void row(PrintWriter out, Object... columns) {
        out.println(String.join("\t", Arrays.stream(columns).map(Audit::clean).toList()));
    }
    public static void main(String[] args) throws Exception {
        if (args.length == 0) throw new IllegalArgumentException("Expected mods folder, jar or UTF-8 path list");
        var input = Path.of(args[0]);
        var report = args.length >= 2 ? Path.of(args[1]) : Path.of("build/bridge/audit");
        Files.createDirectories(report);
        boolean full = !Arrays.asList(args).contains("--metadata");
        var paths = Files.isDirectory(input) ? Archive.jars(input) : input.toString().endsWith(".jar") ?
                List.of(input) : Files.readAllLines(input).stream().filter(s -> !s.isBlank()).map(Path::of).distinct().toList();
        var base = Api.read();
        int candidates = 0, ok = 0, count = 0, failed = 0;
        long start = System.nanoTime();
        try (var catalog = new ClassCatalog(base);
             var results = new PrintWriter(Files.newBufferedWriter(report.resolve("mods.tsv")));
             var problems = new PrintWriter(Files.newBufferedWriter(report.resolve("issues.tsv")))) {
            if (full && Arrays.asList(args).contains("--together")) for (var jar:paths) {
                try { catalog.index(Archive.inspect(jar)); }
                catch (IOException | RuntimeException ex) { System.err.println("Cannot include "+jar+" in shared index: "+ex); }
            }
            var api=catalog.shared();
            row(results, "id", "version", "classes", "issues", "special", "dependencies", "file");
            row(problems, "id", "issue", "location", "file");
            for (Path path : paths) {
                String label = path.getFileName().toString();
                try {
                    var sample = Archive.inspect(path);
                    if (sample == null) { row(results, "SKIPPED", "-", 0, 0, "-", "-", path); continue; }
                    candidates++;
                    label = sample.label();
                    Set<String> issues = new TreeSet<>(sample.blockers());
                    var tr = new Translator(api, issues);
                    int classes;
                    String structural;
                    try (var zip = new ZipFile(path.toFile())) {
                        Archive.validate(zip, issues);
                        tr.inspect(sample, zip);
                        structural = String.join(", ", issues);
                        var sources = zip.stream().filter(e -> e.getName().endsWith(".class") && !e.getName().startsWith("META-INF/")).toList();
                        classes = sources.size();
                        if (full) {
                            for (var entry : sources) tr.declare(entry.getName(), Archive.bytes(zip, entry));
                            List<byte[]> output = new ArrayList<>();
                            for (var entry : sources) output.add(tr.translate(Archive.bytes(zip, entry)));
                            for (byte[] target : output) tr.check(target);
                            tr.finish();
                            if (issues.isEmpty()) Stage.verifyResources(zip,tr,issues);
                            long offline = tr.locations().keySet().stream().filter(x -> x.startsWith("DATAGEN ")).count();
                            if (offline > 0) structural += " offline-datagen=" + offline;
                            count += tr.rewritten();
                        }
                    }
                    if (issues.isEmpty()) ok++;
                    for (String reason : issues) row(problems, label, reason, tr.locations().getOrDefault(reason, "-"), path);
                    row(results, label, sample.version(), classes, issues.size(), structural, String.join(",", sample.dependencies()), path);
                    results.flush(); problems.flush();
                } catch (Exception | LinkageError e) {
                    failed++;
                    row(results, "ERROR", label, 0, 1, e, "-", path);
                    row(problems, label, e, Arrays.stream(e.getStackTrace()).limit(3).toList(), path);
                }
            }
            if (Arrays.asList(args).contains("--together")) System.out.printf("Cross-archive symbols %d, ambiguous %d%n",catalog.resolved(),catalog.conflicts());
        }
        System.out.printf(Locale.ROOT, "Inputs %d, candidates %d, classes %d, no static blockers %d, errors %d, elapsed %.2fs%n",
                paths.size(), candidates, count, ok, failed, (System.nanoTime() - start) / 1e9);
    }
}
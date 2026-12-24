package com.hp.legacybridge.boot;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 在常规目录定位器之前提交兼容视图。原生文件与未选中的文件不改变发现流程。 */
public final class Discovery implements IModFileCandidateLocator {
    private static final Logger LOG = LoggerFactory.getLogger("LegacyBridge");
    private static final String RUNTIME = "/META-INF/legacybridge/runtime.jar";
    @Override public int getPriority() { return HIGHEST_SYSTEM_PRIORITY + 10; }
    @Override public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        Path mods = FMLPaths.MODSDIR.get();
        var active = new TreeSet<String>();
        var accepted = new TreeSet<String>();
        System.clearProperty("legacybridge.internal.mods");
        System.clearProperty("legacybridge.internal.hooks");
        try {
            if (!FMLLoader.versionInfo().mcVersion().equals("1.21.1"))
                throw new IOException("This LegacyBridge build requires Minecraft 1.21.1");
            Path root = FMLPaths.GAMEDIR.get().resolve(".legacybridge");
            Files.createDirectories(root);
            Path session = Files.createTempDirectory(root, "session-").toAbsolutePath().normalize();
            session.toFile().deleteOnExit();
            Path runtime = session.resolve("legacybridge-runtime.jar");
            try (var data = Discovery.class.getResourceAsStream(RUNTIME)) {
                if (data == null) throw new IOException("Missing embedded runtime module");
                Files.copy(data, runtime);
                runtime.toFile().deleteOnExit();
            }
            if (pipeline.addPath(runtime, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR).isEmpty())
                throw new IOException("NeoForge did not accept the LegacyBridge runtime");
            Properties options = new Properties();
            Path config = FMLPaths.CONFIGDIR.get().resolve("legacybridge.properties");
            if (Files.isRegularFile(config)) try (var reader = Files.newBufferedReader(config)) { options.load(reader); }
            var include = ids(options, "include");
            var exclude = ids(options, "exclude");
            Path reportPath = root.resolve("latest.txt");
            var nestedSession = new NestedArchives.Session(session, mods);
            List<Archive.Input> inputs = new ArrayList<>();
            try (PrintWriter report = new PrintWriter(Files.newBufferedWriter(reportPath))) {
                report.println("LegacyBridge 1.20.1 Forge -> " + FMLLoader.versionInfo().mcAndNeoFormVersion());
                for (Path file : Archive.jars(mods)) {
                    if (context.isLocated(file)) continue;
                    Archive.Input input;
                    try { input = Archive.inspect(file); }
                    catch (Exception ex) {
                        LOG.warn("Could not inspect {}; deferring to the native locator", file, ex);
                        report.println("NATIVE " + file.getFileName() + " " + ex);
                        continue;
                    }
                    if (input == null) continue;
                    if (!Collections.disjoint(exclude, input.ids()) || !include.isEmpty() && Collections.disjoint(include, input.ids())) {
                        report.println("EXCLUDED " + input.label() + " " + file.getFileName());
                        continue;
                    }
                    inputs.add(input);
                }
                LOG.info("LegacyBridge found {} selected 1.20.1 Forge archives in {}", inputs.size(), mods);
                if (inputs.isEmpty()) return;
                try (var catalog=new ClassCatalog(Api.read())) {
                    if (inputs.size()>1) for (var input:inputs) {
                        try { catalog.index(input); }
                        catch (IOException ex) { report.println("INDEX ERROR "+input.file()+" "+ex); }
                    }
                    var api=catalog.shared();
                    for (var input : inputs) {
                        Path source = input.file();
                        long start = System.nanoTime();
                        try {
                            var nested = nestedSession.root();
                            var stage = Stage.build(input, api, session, nested);
                            for (var line : nested.report) report.println("JIJ " + input.label() + " " + line);
                            stage.locations().forEach((key,detail) -> {
                                if (key.startsWith("DATAGEN ")) report.println(key + " " + detail);
                            });
                            if (!stage.errors().isEmpty()) {
                                report.println("REJECT " + input.label() + " " + source);
                                for (var problem : stage.errors()) report.println("  " + problem + " @ " + stage.locations().getOrDefault(problem, "-"));
                                String detail = input.label() + " (" + stage.errors().size() + ") " + stage.errors().iterator().next();
                                LOG.error("LegacyBridge rejected {}. Full report: {}", detail, reportPath);
                                pipeline.addIssue(ModLoadingIssue.error("LegacyBridge rejected {0}. See .legacybridge/latest.txt", detail).withAffectedPath(source));
                                continue;
                            }
                            var view = stage.open();
                            if (!context.addLocated(source)) {
                                view.close();
                                throw new IOException("A different locator already claimed " + source);
                            }
                            if (pipeline.addJarContent(view, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR).isEmpty()) {
                                view.close();
                                throw new IOException("NeoForge rejected the translated view");
                            }
                            accepted.addAll(input.ids());
                            accepted.addAll(nested.ids);
                            System.setProperty("legacybridge.internal.mods", String.join(",",accepted));
                            if (active.addAll(stage.features())) {
                                System.setProperty("legacybridge.internal.hooks", String.join(",",active));
                                LOG.info("LegacyBridge enabled runtime hooks: {}",active);
                                report.println("HOOKS " + String.join(",",active));
                            }
                            long elapsed = (System.nanoTime() - start) / 1_000_000L;
                            report.printf("ACCEPT %s %s classes=%d resources=%d time=%dms %s%n",
                                    input.label(), input.version(), stage.classes(), stage.resources(), elapsed, source.getFileName());
                            LOG.info("LegacyBridge submitted {} {} ({} classes, {} resources, {} ms) to NeoForge",
                                    input.label(), input.version(), stage.classes(), stage.resources(), elapsed);
                        } catch (Exception | LinkageError ex) {
                            report.println("ERROR " + source + " " + ex);
                            fail(pipeline, source, ex);
                        } finally { report.flush(); }
                    }
                    report.printf("CROSS_ARCHIVE resolved=%d ambiguous=%d%n",catalog.resolved(),catalog.conflicts());
                }
            }
        } catch (Exception | LinkageError ex) { fail(pipeline, mods, ex); }
    }
    private static Set<String> ids(Properties options, String key) {
        String text = System.getProperty("legacybridge." + key, options.getProperty(key, ""));
        Set<String> ids = new TreeSet<>();
        for (var item : text.split(",")) if (!item.isBlank()) ids.add(item.trim());
        return ids;
    }
    private static void fail(IDiscoveryPipeline pipeline, Path path, Throwable cause) {
        LOG.error("LegacyBridge failed at {}", path, cause);
        pipeline.addIssue(ModLoadingIssue.error("LegacyBridge failed: {0}", cause.toString()).withAffectedPath(path).withCause(cause));
    }
}
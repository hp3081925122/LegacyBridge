package com.hp.legacybridge.boot;

import com.google.gson.JsonParser;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.neoforgespi.locating.*;
import org.slf4j.LoggerFactory;

/** 让加载器先选择嵌套依赖，再用实际入选文件的元数据校验原模组的版本范围。 */
public final class NativeDependencies implements IDependencyLocator {
    static final String REQUEST = "META-INF/legacybridge/required-mixinextras.txt";
    private static final String META = "META-INF/jarjar/metadata.json";
    @Override public int getPriority() { return LOWEST_SYSTEM_PRIORITY - 1; }
    @Override public void scanMods(List<IModFile> loadedMods, IDiscoveryPipeline pipeline) {
        var log = LoggerFactory.getLogger("LegacyBridge");
        for (var input : loadedMods) {
            if (!(input.getDiscoveryAttributes().locator() instanceof Discovery)) continue;
            Path request = input.findResource(REQUEST);
            if (!Files.isRegularFile(request)) continue;
            try {
                String range = Files.readString(request).trim();
                String actual = selected(loadedMods);
                if (actual == null || !Archive.accepts(range,actual))
                    throw new IOException("MixinExtras " + range + " required, selected " + actual);
                log.info("LegacyBridge verified MixinExtras {} for {} requiring {}",actual,input.getFileName(),range);
            } catch (IOException | RuntimeException error) {
                log.error("LegacyBridge dependency check failed for {}",input.getFileName(),error);
                pipeline.addIssue(ModLoadingIssue.error("LegacyBridge: {0} requires a compatible MixinExtras version: {1}",
                        input.getFileName(),error.getMessage()).withAffectedPath(input.getFilePath()));
            }
        }
    }
    private static String selected(List<IModFile> files) throws IOException {
        for (var file : files) {
            if (!"mixinextras.neoforge".equals(file.getSecureJar().name())) continue;
            var parent = file.getDiscoveryAttributes().parent();
            if (parent != null && Files.isRegularFile(parent.findResource(META))) {
                try (var reader = Files.newBufferedReader(parent.findResource(META))) {
                    for (var entry : JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("jars")) {
                        var item = entry.getAsJsonObject();
                        var key = item.getAsJsonObject("identifier");
                        if (!key.get("group").getAsString().equals("io.github.llamalad7")
                                || !key.get("artifact").getAsString().equals("mixinextras-neoforge")) continue;
                        String path = item.get("path").getAsString();
                        if (!path.endsWith("/" + file.getFileName())) continue;
                        return item.getAsJsonObject("version").get("artifactVersion").getAsString();
                    }
                }
            }
            return file.getSecureJar().moduleDataProvider().descriptor().rawVersion().orElse(null);
        }
        return null;
    }
}
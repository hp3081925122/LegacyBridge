package com.hp.legacybridge.boot;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;

import static org.objectweb.asm.Opcodes.*;

/** 仅索引配置界面、自动配置和数学工具，避免将同作者的其他前置误识别成配置库。 */
public final class ClothConfigTypes {
    private static final String GUI = "me/shedaniel/clothconfig2/";
    private static final String AUTO = "me/shedaniel/autoconfig/";
    private static final List<String> ROOTS = List.of(GUI, AUTO, "me/shedaniel/math/", "me/shedaniel/clothconfig/");
    private static final String SHADED = "me/shedaniel/cloth/clothconfig/shadowed/";
    private ClothConfigTypes() {}

    public static boolean indexed(String name) {
        for (String prefix : ROOTS) if (name.startsWith(prefix)) return true;
        return false;
    }
    public static boolean owns(String name) { return indexed(name) || name.startsWith(SHADED); }
    public static boolean referenced(String constants) {
        if (!constants.contains("me/shedaniel/")) return false;
        for (String prefix : ROOTS) if (constants.contains(prefix)) return true;
        return constants.contains(SHADED);
    }

    // 内置旧库使用原生前置时，检查真实入口。普通用户未安装配置库时不主动加载它的客户端类。
    static void verifyProvider(ZipFile old, Path installed) throws IOException {
        if (old.getEntry(AUTO + "util/forge/UtilsImpl.class") == null || old.getEntry(GUI + "api/ConfigBuilder.class") == null)
            throw new IOException("Unrecognized embedded Cloth Config API");
        try (var zip = new ZipFile(installed.toFile())) {
            check(zip, GUI + "api/ConfigBuilder", "create()L" + GUI + "api/ConfigBuilder;", true);
            check(zip, GUI + "api/ConfigBuilder", "build()Lnet/minecraft/client/gui/screens/Screen;", false);
            check(zip, AUTO + "AutoConfig", "register(Ljava/lang/Class;L" + AUTO + "serializer/ConfigSerializer$Factory;)L"
                    + AUTO + "ConfigHolder;", true);
            check(zip, AUTO + "util/neoforge/UtilsImpl", "getConfigFolder()Ljava/nio/file/Path;", true);
        }
    }
    private static void check(ZipFile zip, String type, String member, boolean isStatic) throws IOException {
        var entry = zip.getEntry(type + ".class");
        if (entry != null) {
            var reader = new ClassReader(Archive.bytes(zip, entry));
            int flags = Api.describe(reader, false).entries().getOrDefault(member, 0);
            if (type.equals(reader.getClassName()) && (reader.getAccess() & ACC_PUBLIC) != 0
                    && (flags & ACC_PUBLIC) != 0 && ((flags & ACC_STATIC) != 0) == isStatic) return;
        }
        throw new IOException("Incompatible native Cloth Config API: " + type + "." + member);
    }
}

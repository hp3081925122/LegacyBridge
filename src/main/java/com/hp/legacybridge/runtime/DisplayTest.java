package com.hp.legacybridge.runtime;

import java.util.function.*;
import net.neoforged.fml.IExtensionPoint;

/** 保留旧服列表中用于比较版本的扩展点。实际网络版本由通道各自声明。 */
public record DisplayTest(Supplier<String> suppliedVersion, BiPredicate<String,Boolean> remoteVersionTest) implements IExtensionPoint {
    public static final String IGNORESERVERONLY = "OHNOES" + "😱".repeat(17);
    public static final Supplier<DisplayTest> IGNORE_SERVER_VERSION = () -> new DisplayTest(IGNORESERVERONLY,(v,s) -> true);
    public static final Supplier<DisplayTest> IGNORE_ALL_VERSION = () -> new DisplayTest("",(v,s) -> true);
    public DisplayTest(String version, BiPredicate<String,Boolean> accept) { this(() -> version, accept); }
}
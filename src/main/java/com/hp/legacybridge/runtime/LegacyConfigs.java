package com.hp.legacybridge.runtime;

import com.electronwill.nightconfig.core.*;
import com.electronwill.nightconfig.core.file.FileConfig;
import com.google.common.collect.MapMaker;
import java.util.*;
import net.neoforged.neoforge.common.ModConfigSpec;

/** 旧模组可自行打开一份 NightConfig 文件。此类配置不占用加载器配置文件名，也不写入其他模组的文件。 */
public final class LegacyConfigs {
    private LegacyConfigs() {}
    private static final Map<Object,CommentedConfig> ACTIVE = new MapMaker().weakKeys().makeMap();
    private static final Map<ModConfigSpec.ConfigValue<?>,ModConfigSpec> OWNERS =
            new MapMaker().weakKeys().weakValues().makeMap();
    private static void attach(UnmodifiableConfig group,ModConfigSpec owner) {
        for (var entry:group.valueMap().values()) {
            if (entry instanceof UnmodifiableConfig nested) attach(nested,owner);
            else if (entry instanceof ModConfigSpec.ConfigValue<?> value) OWNERS.put(value,owner);
        }
    }
    public static ModConfigSpec build(ModConfigSpec.Builder builder) {
        var spec=builder.build();
        attach(spec.getValues(),spec);
        return spec;
    }
    public static <T> org.apache.commons.lang3.tuple.Pair<T,ModConfigSpec> configure(ModConfigSpec.Builder builder,
            java.util.function.Function<ModConfigSpec.Builder,T> consumer) {
        var result=builder.configure(consumer);
        attach(result.getRight().getValues(),result.getRight());
        return result;
    }
    private static void index(UnmodifiableConfig cfg, CommentedConfig data) {
        for (var key : cfg.valueMap().values()) {
            if (key instanceof UnmodifiableConfig children) index(children,data);
            if (key instanceof ModConfigSpec.ConfigValue<?> value) {
                if (data == null) ACTIVE.remove(value); else ACTIVE.put(value,data);
                value.clearCache();
            }
        }
    }
    public static void setConfig(ModConfigSpec spec,CommentedConfig data) {
        if (data == null) ACTIVE.remove(spec);
        else {
            if (!spec.isCorrect(data)) {
                spec.correct(data);
                if (data instanceof FileConfig file) file.save();
            }
            ACTIVE.put(spec,data);
        }
        index(spec.getValues(),data);
        spec.afterReload();
    }
    public static boolean isLoaded(ModConfigSpec spec) { return spec.isLoaded() || ACTIVE.containsKey(spec); }
    public static void save(ModConfigSpec spec) {
        var data = ACTIVE.get(spec);
        if (data == null) spec.save();
        else if (data instanceof FileConfig file) file.save();
    }
    public static void save(ModConfigSpec.ConfigValue<?> value) {
        var data = ACTIVE.get(value);
        if (data == null) value.save();
        else if (data instanceof FileConfig file) file.save();
    }
    public static <T> T get(ModConfigSpec.ConfigValue<T> value) {
        var data = ACTIVE.get(value);
        if (data!=null) return value.getRaw(data,value.getPath(),value::getDefault);
        // 标题界面尚无服务器配置，此时只返回默认值，进入存档后仍使用服务端下发的配置。
        var owner=OWNERS.get(value);
        return owner!=null && !owner.isLoaded() ? value.getDefault() : value.get();
    }
    public static <T> void set(ModConfigSpec.ConfigValue<T> value,T result) {
        var data = ACTIVE.get(value);
        if (data == null) value.set(result);
        else { data.set(value.getPath(),result); value.clearCache(); }
    }
}
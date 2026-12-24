package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.*;

/** 每个输入包独立记录当前类实际涉及的前置。只对命中的类检查专有调用。 */
final class IntegrationNames extends Remapper {
    private final Names base;
    boolean criteria;
    private boolean puzzles;
    private boolean balm;
    private boolean kotlin;
    private boolean jei;
    private boolean jade;
    private boolean curios;
    private boolean gecko;
    private boolean architectury;
    private boolean vertexBuffer;
    private byte[] source;
    private Boolean geckoMath;
    IntegrationNames(Names base) { this.base = base; }
    void begin(byte[] source) {
        puzzles = balm = kotlin = jei = jade = curios = gecko = architectury = vertexBuffer = false;
        criteria = false;
        this.source = source;
        geckoMath = null;
    }
    @Override public String map(String name) {
        if (name.equals("me/shedaniel/autoconfig/util/forge/UtilsImpl"))
            return "me/shedaniel/autoconfig/util/neoforge/UtilsImpl";
        if (name.equals(Api.MC + "advancements/CriteriaTriggers") || name.equals(Api.MC + "advancements/critereon/ContextAwarePredicate")
                || name.equals(Api.MC + "advancements/critereon/EntityPredicate")) criteria = true;
        if (name.startsWith(BookshelfCalls.ROOT)) return BookshelfCalls.map(name);
        if (name.startsWith(PuzzlesCalls.ROOT)) {
            puzzles = true;
            return PuzzlesCalls.map(name);
        }
        if (name.startsWith(BalmCalls.ROOT)) {
            balm = true;
            return BalmCalls.map(name);
        }
        if (name.startsWith(KotlinCalls.ROOT)) {
            kotlin = true;
            return KotlinCalls.map(name);
        }
        if (name.startsWith(ArchitecturyCalls.ROOT)) {
            architectury = true;
            return ArchitecturyCalls.map(name);
        }
        if (name.startsWith(GeckoCalls.ROOT)) {
            gecko = true;
            return GeckoCalls.map(name);
        }
        if (name.startsWith(GeckoCalls.MATH)) {
            // 仅核对引用旧数学库的类，避免干扰独立使用该库的其他前置。
            if (geckoMath == null) geckoMath = new String(source,java.nio.charset.StandardCharsets.ISO_8859_1).contains(GeckoCalls.ROOT);
            if (geckoMath) return GeckoCalls.map(name);
        }
        if (name.startsWith("mezz/jei/")) {
            jei = true;
            return JeiCalls.map(name);
        }
        if (name.startsWith("snownee/jade/")) {
            jade = true;
            return JadeCalls.map(name);
        }
        if (name.startsWith("top/theillusivec4/curios/")) {
            curios = true;
            return CuriosCalls.map(name);
        }
        if (name.startsWith(Api.FG + "common/util/")) {
            String type = name.substring((Api.FG + "common/util/").length());
            switch (type) {
                case "LazyOptional", "NonNullConsumer", "NonNullFunction", "NonNullPredicate", "NonNullSupplier":
                    return Api.LIB + "cap/" + type;
            }
        }
        return base.map(name);
    }
    @Override public Object mapValue(Object value) {
        if (value instanceof org.objectweb.asm.Type type && type.getSort() == org.objectweb.asm.Type.OBJECT
                && type.getInternalName().equals(WidgetCalls.SCREEN_DIR + "multiplayer/Realms32bitWarningScreen"))
            return org.objectweb.asm.Type.getObjectType(Api.LIB + "ui/LegacySimpleOptions$RetiredRealmsWarning");
        Object mapped = super.mapValue(value);
        return mapped instanceof org.objectweb.asm.Handle handle ? KotlinCalls.handle(handle) : mapped;
    }
    @Override public String mapMethodName(String owner,String name,String desc) {
        if (owner.equals(BookshelfCalls.ROOT + "api/util/MathsHelper") && name.equals("nextIntInclusive")
                && desc.equals("(Ljava/util/Random;II)I")) return "nextInt";
        if (owner.startsWith(PuzzlesCalls.ROOT)) return PuzzlesCalls.method(owner,name,desc);
        if (name.equals("getEventBus$kfflang") && owner.equals(KotlinCalls.ROOT + "KotlinModContainer")
                && desc.equals("()L" + Api.FG + "eventbus/api/IEventBus;")) return "getEventBus";
        if (name.equals("arch$tab")) architectury = true;
        if ((name.equals("renderBackBackground") || name.equals("renderScrollBar") || name.equals("fillGradient"))
                && desc.contains("L" + RenderCalls.V + "BufferBuilder;")) vertexBuffer = true;
        return base.mapMethodName(owner,name,desc);
    }
    @Override public String mapFieldName(String owner,String name,String desc) {
        if (owner.startsWith(PuzzlesCalls.ROOT)) return PuzzlesCalls.field(owner,name);
        return base.mapFieldName(owner,name,desc);
    }
    @Override public String mapInvokeDynamicMethodName(String name,String desc) { return base.mapInvokeDynamicMethodName(name,desc); }
    void adapt(Api api,ClassNode node,List<MethodNode> generated,Set<String> errors) {
        if (puzzles) PuzzlesCalls.patch(api,node,generated);
        if (balm) BalmCalls.patch(api,node);
        if (kotlin) KotlinCalls.patch(node,errors);
        if (vertexBuffer) ClothRenderCalls.patch(api, node, generated);
        if (architectury) ArchitecturyCalls.patch(api,node,generated);
        if (jei) JeiCalls.patch(api,node,generated);
        if (jade) JadeCalls.patch(api,node,errors);
        if (gecko) GeckoCalls.patch(api,node,generated,errors);
        if (curios) CuriosCalls.patch(api,node,generated,errors);
    }
}

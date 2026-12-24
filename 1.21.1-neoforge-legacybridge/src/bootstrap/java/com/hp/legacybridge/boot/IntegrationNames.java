package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.*;

/** 每个输入包独立记录当前类实际涉及的前置。只对命中的类检查专有调用。 */
final class IntegrationNames extends Remapper {
    private final Names base;
    private boolean jei;
    private boolean jade;
    private boolean curios;
    IntegrationNames(Names base) { this.base = base; }
    void begin() { jei = false; jade = false; curios = false; }
    @Override public String map(String name) {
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
    @Override public String mapMethodName(String owner,String name,String desc) { return base.mapMethodName(owner,name,desc); }
    @Override public String mapFieldName(String owner,String name,String desc) { return base.mapFieldName(owner,name,desc); }
    @Override public String mapInvokeDynamicMethodName(String name,String desc) { return base.mapInvokeDynamicMethodName(name,desc); }
    void adapt(Api api,ClassNode node,List<MethodNode> generated,Set<String> errors) {
        if (jei) JeiCalls.patch(api,node,generated);
        if (jade) JadeCalls.patch(api,node,errors);
        if (curios) CuriosCalls.patch(api,node,generated,errors);
    }
}

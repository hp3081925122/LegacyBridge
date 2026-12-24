package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static com.hp.legacybridge.boot.Calls.*;

final class WidgetCalls {
    static final String UI=MC+"client/gui/components/";
    static final String GRAPHICS=MC+"client/gui/GuiGraphics";
    static final String WIDGET=UI+"AbstractWidget";
    static final String LIST=UI+"AbstractSelectionList";
    static final String OPTIONS=UI+"OptionsList";
    static final String LISTS=LIB+"ui/LegacyLists";
    static final String RENDER_DESC="(L"+GRAPHICS+";IIF)V";
    static final String NARRATE="(L"+MC+"client/gui/narration/NarrationElementOutput;)V";
    static final String SCREEN_DIR=MC+"client/gui/screens/";
    static final String CHAIN=MC+"client/renderer/PostChain";
    private static final Map<String,String> BASES=Map.of(UI+"ImageButton",LIB+"ui/LegacyImageButton",
            LIST,LISTS+"$Basic",UI+"ObjectSelectionList",LISTS+"$Entries",UI+"ContainerObjectSelectionList",LISTS+"$Controls",
            OPTIONS,LISTS+"$Settings");
    private static final Set<String> EDGES=Set.of("x0","x1","y0","y1","height");
    private static final Set<String> OLD_METHODS=Set.of("getLeft","getTop","setLeftPos","setRenderSelection",
            "setRenderBackground","setRenderTopAndBottom","updateSize","addBig","addSmall");
    private WidgetCalls() {}

    // 选项页的 Mixin 必须继承原版目标实际拥有的基类，普通旧子类仍使用含选项数组的适配器。
    private static void optionsMixin(ClassNode type) {
        String old = LIB + "ui/LegacySimpleOptions";
        String current = SCREEN_DIR + "options/OptionsSubScreen";
        String args = "(L" + SCREEN_DIR + "Screen;L" + MC + "client/Options;L" + MC + "network/chat/Component;";
        type.superName = current;
        if (type.signature != null) type.signature = type.signature.replace("L" + old + ";", "L" + current + ";");
        for (var method : type.methods) for (var op : method.instructions) {
            if (op instanceof MethodInsnNode call && call.owner.equals(old) && call.getOpcode() == INVOKESPECIAL) {
                if (call.name.equals("<init>") && call.desc.equals(args + "[L" + MC + "client/OptionInstance;)V")) {
                    method.instructions.insertBefore(call, new InsnNode(POP));
                    call.desc = args + ")V";
                }
                call.owner = current;
            }
            if (op instanceof FieldInsnNode field && field.owner.equals(old)) field.owner = current;
        }
    }

    static void prepare(ClassNode type,Api api,Names names,Extensions extensions) {
        if (type.superName==null) return;
        if (type.superName.equals(LIB + "ui/LegacySimpleOptions") && InjectionPoints.present(type)) optionsMixin(type);
        String after=BASES.get(type.superName);
        if (after!=null) {
            if (type.signature!=null) type.signature=type.signature.replace("L"+type.superName,"L"+after);
            type.superName=after;
            if (after.startsWith(LISTS)) names.features.add("Lists");
        }
        for (var method:type.methods) {
            if (method.name.equals("render") && method.desc.equals(RENDER_DESC) && (method.access&ACC_STATIC)==0
                    && api.inherits(type.name,WIDGET)) {
                extensions.allowWidgetOverride(method.name + method.desc);
            }
            if (method.name.equals("updateNarration") && method.desc.equals(NARRATE) && (method.access&ACC_STATIC)==0) {
                if (api.inherits(type.name,LIST)) method.name="updateWidgetNarration";
                else if ((method.access&ACC_PUBLIC)!=0 && api.inherits(type.name,GUI_EVENT)
                        && !api.inherits(type.name,MC+"client/gui/narration/NarrationSupplier"))
                    type.interfaces.add(MC+"client/gui/narration/NarrationSupplier");
            }
            if (method.name.equals("renderList") && method.desc.equals(RENDER_DESC) && api.inherits(type.name,LIST))
                method.name="renderListItems";
            for (var insn:method.instructions) {
                if (insn instanceof TypeInsnNode t && t.getOpcode()==NEW && BASES.containsKey(t.desc))
                    t.desc=BASES.get(t.desc);
                else if (insn instanceof MethodInsnNode m && m.name.equals("tick") && m.desc.equals("()V")
                        && api.inherits(m.owner,EDIT)) names.features.add("EditClock");
            }
        }
    }
    static boolean field(Api api,InsnList list,FieldInsnNode f) {
        if (!f.desc.equals("I") || !EDGES.contains(f.name) || !api.inherits(f.owner,LIST)) return false;
        var match=api.link(f.owner,f.name,f.desc);
        if (match!=null && !match.owner().equals(WIDGET) && !match.owner().equals(LIST)) return false;
        if (f.getOpcode()!=GETFIELD && f.getOpcode()!=PUTFIELD) return false;
        var signature=f.getOpcode()==GETFIELD ? "(L"+LIST+";)I" : "(L"+LIST+";I)V";
        list.set(f,direct(LISTS,f.name,signature));
        return true;
    }
    static boolean method(Api api,MethodInsnNode m) {
        String owner=m.owner;
        if (m.name.equals("<init>")) {
            if (owner.equals(CHAIN)) m.desc=m.desc.replace("L"+MC+"server/packs/resources/ResourceManager;",
                    "L"+MC+"server/packs/resources/ResourceProvider;");
            if (!BASES.containsKey(owner)) return false;
            m.owner=BASES.get(owner);
            return true;
        }
        if (m.name.equals("renderList") && m.desc.equals(RENDER_DESC) && api.inherits(owner,LIST)) {
            m.name="renderListItems";
            return true;
        }
        if (m.name.equals("updateNarration") && m.desc.equals(NARRATE) && m.getOpcode()==INVOKESPECIAL && api.inherits(owner,LIST)) {
            m.name="updateWidgetNarration";
            return true;
        }
        if (m.getOpcode()==INVOKESTATIC) return false;
        String receiver,target;
        if (OLD_METHODS.contains(m.name) && api.inherits(owner,LIST)) {
            receiver=api.inherits(owner,OPTIONS) && m.name.startsWith("add") ? OPTIONS : LIST;
            target=LISTS;
        } else if (m.name.equals("tick") && m.desc.equals("()V") && api.inherits(owner,EDIT) && api.link(owner,m.name,m.desc)==null) {
            receiver=EDIT;
            target=LIB+"ui/Widgets";
        } else if ((m.name.equals("setTooltipDelay") || m.name.equals("renderTexture")) && api.inherits(owner,WIDGET)) {
            receiver=WIDGET;
            target=LIB+"ui/Widgets";
        } else if (owner.equals(GRAPHICS) && (m.name.equals("blitRepeating") || m.name.equals("blitNineSliced"))) {
            receiver=GRAPHICS;
            target=LIB+"ui/Widgets";
        } else return false;
        String desc=withReceiver(receiver,m.desc);
        var hit=api.link(target,m.name,desc);
        if (hit==null || !hit.isStatic()) return false;
        redirect(m,target,m.name,desc);
        return true;
    }
}
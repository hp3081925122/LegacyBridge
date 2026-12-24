package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;

/** 仅调整 Jade 插件接口。服务端数据回调仍交给原生 Jade 调度和传输。 */
final class JadeCalls {
    private static final String ROOT = "snownee/jade/api/";
    private static final String HELPER = LIB + "jade/JadeBridge";
    private static final String GROUPS = ROOT + "view/IServerExtensionProvider";
    private static final String COLLECTED = ROOT + "callback/JadeTooltipCollectedCallback";
    private static final String AFTER = ROOT + "callback/JadeAfterRenderCallback";
    private static final String PROGRESS = ROOT + "ui/ProgressStyle";
    private static final String BOX = ROOT + "ui/BoxStyle";
    private static final String IDS = ROOT + "JadeIds";
    private JadeCalls() {}

    static String map(String type) {
        return switch (type) {
            case ROOT + "IBlockComponentProvider" -> HELPER + "$BlockProvider";
            case ROOT + "IEntityComponentProvider" -> HELPER + "$EntityProvider";
            case ROOT + "Identifiers" -> IDS;
            case ROOT + "ui/IProgressStyle" -> PROGRESS;
            case ROOT + "ui/IBoxStyle" -> BOX;
            case "snownee/jade/impl/ui/ProgressArrowElement" -> HELPER + "$Arrow";
            case GROUPS -> HELPER + "$Groups";
            case COLLECTED -> HELPER + "$Collected";
            case AFTER -> HELPER + "$After";
            default -> type;
        };
    }
    private static void field(FieldInsnNode field) {
        if (!field.owner.equals(IDS)) return;
        if (field.name.equals("MC_CHICKEN_EGG")) field.owner = HELPER;
        field.name = switch (field.name) {
            case "CORE_REGISTRY_NAME" -> "DEBUG_REGISTRY_NAME";
            case "MC_BLOCK_STATES" -> "DEBUG_BLOCK_STATES";
            case "PACKET_REQUEST_TILE" -> "PACKET_REQUEST_BLOCK";
            case "MC_ITEM_STORAGE_DETAILED_AMOUNT","MC_ITEM_STORAGE_NORMAL_AMOUNT",
                    "MC_ITEM_STORAGE_SHOW_NAME_AMOUNT","MC_ITEM_STORAGE_ITEMS_PER_LINE" -> "UNIVERSAL_" + field.name.substring(3);
            default -> field.name;
        };
    }
    private static void call(Api api,MethodInsnNode m,Set<String> errors) {
        if (!m.owner.startsWith(ROOT)) return;
        if (m.owner.equals(ROOT + "IWailaClientRegistration") || m.owner.equals(ROOT + "IWailaCommonRegistration")) {
            m.desc = m.desc.replace(HELPER + "$BlockProvider;",ROOT + "IComponentProvider;")
                    .replace(HELPER + "$EntityProvider;",ROOT + "IComponentProvider;")
                    .replace(HELPER + "$After;",AFTER + ";")
                    .replace(HELPER + "$Collected;",COLLECTED + ";")
                    .replace(HELPER + "$Groups;",GROUPS + ";");
        }
        String signature = m.getOpcode()==INVOKESTATIC ? m.desc : withReceiver(m.owner,m.desc);
        if (api.link(HELPER,m.name,signature)!=null) {
            redirect(m,HELPER,m.name,signature);
            return;
        }
        if (m.owner.equals(PROGRESS) && m.getOpcode()==INVOKEINTERFACE) {
            m.setOpcode(INVOKEVIRTUAL);
            m.itf = false;
        }
        if (m.owner.equals(BOX) && (m.getOpcode()==INVOKEINTERFACE || m.name.equals("<init>")))
            errors.add("Unsupported custom Jade box style " + m.name + m.desc);
    }
    private static Handle handle(Api api,Handle h,Set<String> errors) {
        if (!h.getOwner().startsWith(ROOT) || h.getTag()<H_INVOKEVIRTUAL || h.getTag()==H_NEWINVOKESPECIAL) return h;
        int op = h.getTag()==H_INVOKESTATIC ? INVOKESTATIC : h.isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL;
        var m = new MethodInsnNode(op,h.getOwner(),h.getName(),h.getDesc(),h.isInterface());
        call(api,m,errors);
        int tag = m.getOpcode()==INVOKESTATIC ? H_INVOKESTATIC : m.itf ? H_INVOKEINTERFACE : H_INVOKEVIRTUAL;
        return new Handle(tag,m.owner,m.name,m.desc,m.itf);
    }
    static void patch(Api api,ClassNode node,Set<String> errors) {
        if (node.interfaces.contains(PROGRESS) || node.interfaces.contains(BOX))
            errors.add("Unsupported custom Jade style implementation " + node.name);
        for (var method : node.methods) for (var i : method.instructions) {
            if (i instanceof MethodInsnNode m) call(api,m,errors);
            else if (i instanceof FieldInsnNode f) {
                field(f);
                if (f.owner.equals(BOX)) errors.add("Unsupported legacy Jade style field " + f.name);
            } else if (i instanceof InvokeDynamicInsnNode indy) {
                for (int n=0;n<indy.bsmArgs.length;n++) if (indy.bsmArgs[n] instanceof Handle h)
                    indy.bsmArgs[n] = handle(api,h,errors);
            } else if (i instanceof LdcInsnNode constant && constant.cst instanceof Handle h)
                constant.cst = handle(api,h,errors);
        }
    }
}

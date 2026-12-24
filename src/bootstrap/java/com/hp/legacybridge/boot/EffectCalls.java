package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;
import static com.hp.legacybridge.boot.Calls.*;

/** 旧周期效果在执行后继续存在，结束仍由持续时间或主动移除控制。 */
final class EffectCalls {
    static final String BASE=MC+"world/effect/MobEffect";
    static final String POTION=MC+"world/item/alchemy/Potion";
    static final String TARGET=LIB+"LegacyAlchemy";
    static final String LIVING=MC+"world/entity/LivingEntity";
    private static final String TICK="(L"+LIVING+";I)";
    private static final String TREATMENT=TARGET+"$Treatment";
    private static final String CURES="(Ljava/util/Set;L"+BASE+"Instance;)V";
    static boolean forward(Api api,ClassNode node,MethodNode method,List<MethodNode> created) {
        if ((method.access&ACC_STATIC)!=0) return false;
        if (method.name.equals("applyEffectTick") && method.desc.equals(TICK+"V") && api.inherits(node.name,BASE)) {
            var bridge=new MethodNode(ACC_PUBLIC|ACC_SYNTHETIC|ACC_BRIDGE,method.name,TICK+"Z",null,null);
            bridge.visitVarInsn(ALOAD,0);
            bridge.visitVarInsn(ALOAD,1);
            bridge.visitVarInsn(ILOAD,2);
            bridge.visitMethodInsn(INVOKEVIRTUAL,node.name,method.name,method.desc,false);
            bridge.visitInsn(ICONST_1);
            bridge.visitInsn(IRETURN);
            created.add(bridge);
            return true;
        }
        if (method.name.equals("getCurativeItems") && method.desc.equals("()Ljava/util/List;") && api.inherits(node.name,BASE)) {
            if (!node.interfaces.contains(TREATMENT)) node.interfaces.add(TREATMENT);
            var bridge=new MethodNode(ACC_PUBLIC|ACC_SYNTHETIC,"fillEffectCures",CURES,null,null);
            bridge.visitVarInsn(ALOAD,0);
            bridge.visitVarInsn(ALOAD,1);
            bridge.visitMethodInsn(INVOKESTATIC,TARGET,"customize","(L"+TREATMENT+";Ljava/util/Set;)V",false);
            bridge.visitInsn(RETURN);
            created.add(bridge);
            return true;
        }
        return false;
    }
    static void tick(Api api,InsnList body,MethodInsnNode method) {
        if (method.name.equals("applyEffectTick") && method.desc.equals(TICK+"V") && api.inherits(method.owner,BASE)
                && api.link(method.owner,method.name,method.desc)==null) {
            method.desc=TICK+"Z";
            body.insert(method,new InsnNode(POP));
        }
    }
    static boolean redirect(Api api,MethodInsnNode m) {
        String owner=m.owner;
        if (owner.equals(BASE+"Instance") || owner.equals(BASE+"Util") || owner.equals(POTION)
                || owner.equals(MC+"world/entity/AreaEffectCloud") || owner.equals(BASE)) {
            if (m.getOpcode()==INVOKESPECIAL && owner.equals(BASE) && m.name.equals("getCurativeItems"))
                m.name="defaultRemedies";
        } else if (m.name.equals("curePotionEffects") && api.inherits(owner,LIVING)) owner=LIVING;
        else if ((m.name.equals("addAttributeModifier") || m.name.equals("addAttributeModifiers")
                || m.name.equals("removeAttributeModifiers") || m.name.equals("getCurativeItems"))
                && api.inherits(owner,BASE) && api.link(owner,m.name,m.desc)==null) owner=BASE;
        else return false;
        var desc=m.getOpcode()==INVOKESTATIC ? m.desc : withReceiver(owner,m.desc);
        var match=api.link(TARGET,m.name,desc);
        if (match==null || !match.isStatic()) return false;
        Calls.redirect(m,TARGET,m.name,desc);
        return true;
    }
}
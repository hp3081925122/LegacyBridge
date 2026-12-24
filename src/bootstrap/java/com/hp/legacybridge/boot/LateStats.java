package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;

/** 只提前无条件调用、专门登记自定义统计的纯静态入口。保留条件分支、其他注册及初始化代码的时序。 */
final class LateStats {
    private static final String EVENT = NF + "registries/RegisterEvent";
    private static final String REGISTRY = MC + "core/Registry";
    private static final String KEY = MC + "resources/ResourceKey";
    private static final String ID_ARG = "(L"+ID+";)V";
    private final Set<String> direct = new HashSet<>();
    String modId;

    void scan(ClassReader reader,Api.Shape shape) {
        if (shape.entries().keySet().stream().noneMatch(k -> k.contains("/FMLCommonSetupEvent;"))) return;
        reader.accept(new ClassVisitor(ASM9) {
            @Override public MethodVisitor visitMethod(int flags,String name,String descriptor,String signature,String[] exceptions) {
                if (!descriptor.equals("(L"+FG+"fml/event/lifecycle/FMLCommonSetupEvent;)V")) return null;
                return new MethodVisitor(ASM9) {
                    boolean branch;
                    @Override public void visitJumpInsn(int opcode,Label label) { branch=true; }
                    @Override public void visitLookupSwitchInsn(Label def,int[] keys,Label[] labels) { branch=true; }
                    @Override public void visitTableSwitchInsn(int min,int max,Label def,Label... labels) { branch=true; }
                    @Override public void visitTryCatchBlock(Label start,Label end,Label handler,String type) { branch=true; }
                    @Override public void visitMethodInsn(int op,String owner,String method,String desc,boolean itf) {
                        if (!branch && op==INVOKESTATIC && desc.equals("()V") && !itf) direct.add(owner+"."+method);
                    }
                };
            }
        },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
    }
    private static boolean registersOnly(MethodNode method) {
        if ((method.access&ACC_STATIC)==0 || !method.desc.equals(ID_ARG) || !method.tryCatchBlocks.isEmpty()) return false;
        int registry=0,registered=0;
        for (var step:method.instructions) {
            if (step.getOpcode()<0) continue;
            if (step instanceof FieldInsnNode f && f.getOpcode()==GETSTATIC) {
                if (f.owner.equals(BUILTIN) && f.name.equals("CUSTOM_STAT")) registry++;
                else if (!(f.owner.equals(MC+"stats/Stats") && f.name.equals("CUSTOM") || f.owner.equals(MC+"stats/StatFormatter"))) return false;
            } else if (step instanceof MethodInsnNode m) {
                if (m.owner.equals(REGISTRY) && m.name.equals("register") && m.getOpcode()==INVOKESTATIC) registered++;
                else if (!(m.owner.equals(ID) && (m.name.equals("getPath") || m.name.equals("toString"))
                        || m.owner.equals(MC+"stats/StatType") && m.name.equals("get"))) return false;
            } else if (step.getOpcode()!=ALOAD && step.getOpcode()!=RETURN && step.getOpcode()!=POP) return false;
        }
        return registry==1 && registered==1;
    }
    private static boolean simpleConstants(ClassNode node) {
        for (var method:node.methods) if (method.name.equals("<clinit>")) for (var step:method.instructions) {
            if (step.getOpcode()<0 || step.getOpcode()==RETURN || step.getOpcode()==DUP) continue;
            if (step instanceof LdcInsnNode text && text.cst instanceof String) continue;
            if (step instanceof TypeInsnNode type && type.getOpcode()==NEW && type.desc.equals(ID)) continue;
            if (step instanceof FieldInsnNode f && f.getOpcode()==PUTSTATIC && f.owner.equals(node.name) && f.desc.equals("L"+ID+";")) continue;
            if (step instanceof MethodInsnNode m && m.owner.equals(ID) && Set.of("<init>","fromNamespaceAndPath","parse").contains(m.name)) continue;
            return false;
        }
        return true;
    }
    private boolean entry(ClassNode node,MethodNode method,Set<String> helpers) {
        if ((method.access&ACC_STATIC)==0 || !method.desc.equals("()V") || !direct.contains(node.name+"."+method.name)
                || !method.tryCatchBlocks.isEmpty()) return false;
        int count=0;
        for (var step:method.instructions) {
            if (step.getOpcode()<0 || step.getOpcode()==RETURN) continue;
            if (step instanceof FieldInsnNode f && f.getOpcode()==GETSTATIC && f.owner.equals(node.name) && f.desc.equals("L"+ID+";")) continue;
            if (step instanceof MethodInsnNode m && m.getOpcode()==INVOKESTATIC && m.owner.equals(node.name)
                    && m.desc.equals(ID_ARG) && helpers.contains(m.name)) count++;
            else return false;
        }
        return count>0;
    }
    boolean migrate(ClassNode node) {
        if (direct.isEmpty() || modId==null || !"java/lang/Object".equals(node.superName) || (node.access&ACC_PUBLIC)==0
                || node.visibleAnnotations!=null && !node.visibleAnnotations.isEmpty()) return false;
        Set<String> helpers=new HashSet<>();
        for (var method:node.methods) if (registersOnly(method)) helpers.add(method.name);
        if (helpers.isEmpty() || !simpleConstants(node)) return false;
        var entries=node.methods.stream().filter(m -> entry(node,m,helpers)).toList();
        if (entries.isEmpty()) return false;
        var annotation=node.visitAnnotation("L"+EVENT_SUB+";",true);
        annotation.visit("modid",modId);
        annotation.visitEnum("bus","L"+EVENT_SUB+"$Bus;","MOD");
        annotation.visitEnd();
        var method=new MethodNode(ACC_PUBLIC|ACC_STATIC,"legacybridge$registerStatistics","(L"+EVENT+";)V",null,null);
        method.visitAnnotation("L"+SUBSCRIBE+";",true).visitEnd();
        var end=new Label();
        method.visitVarInsn(ALOAD,0);
        method.visitMethodInsn(INVOKEVIRTUAL,EVENT,"getRegistryKey","()L"+KEY+";",false);
        method.visitFieldInsn(GETSTATIC,MC+"core/registries/Registries","CUSTOM_STAT","L"+KEY+";");
        method.visitJumpInsn(IF_ACMPNE,end);
        for (var target:entries) {
            String guard="legacybridge$registered$"+target.name;
            node.fields.add(new FieldNode(ACC_PRIVATE|ACC_STATIC|ACC_VOLATILE|ACC_SYNTHETIC,guard,"Z",null,null));
            var guardStart=new InsnList();
            var start=new LabelNode();
            guardStart.add(new FieldInsnNode(GETSTATIC,node.name,guard,"Z"));
            guardStart.add(new JumpInsnNode(IFEQ,start));
            guardStart.add(new InsnNode(RETURN));
            guardStart.add(start);
            guardStart.add(new FrameNode(F_SAME,0,null,0,null));
            target.instructions.insert(guardStart);
            method.visitMethodInsn(INVOKESTATIC,node.name,target.name,target.desc,false);
            method.visitInsn(ICONST_1);
            method.visitFieldInsn(PUTSTATIC,node.name,guard,"Z");
        }
        method.visitLabel(end);
        method.visitFrame(F_SAME,0,null,0,null);
        method.visitInsn(RETURN);
        node.methods.add(method);
        return true;
    }
}
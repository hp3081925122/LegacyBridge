package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;

/** 离线解析所有直接引用、继承成员、方法句柄、注解和动态调用。不会执行目标模组。 */
final class Links {
    private final Api api;
    private final Set<String> errors;
    private final Map<String,String> context;
    private String at;
    Links(Api api, Set<String> errors, Map<String,String> context) {
        this.api = api; this.errors = errors; this.context = context;
    }
    private void error(String reason) {
        errors.add(reason);
        context.putIfAbsent(reason, at);
    }
    private void symbol(String owner, String name, String desc, boolean isStatic, boolean method, boolean itf) {
        if (owner.startsWith("[") || !Api.tracked(owner) && api.type(owner) == null) return;
        var shape = api.type(owner);
        if (shape == null) { error("Type " + owner); return; }
        if (method && shape.isInterface() != itf) error("Owner kind " + owner + "." + name + desc);
        var link = api.link(owner, name, desc);
        if (link == null) {
            if (method && !isStatic && objectMember(name, desc)) return;
            // Java 标准库和不属于游戏的可选前置由其自己的加载器处理。
            if (method && !name.equals("<init>") && inheritedLibrary(owner, name, desc, new HashSet<>())) return;
            if (Api.tracked(owner) || name.startsWith("m_") || name.startsWith("f_") || gameParent(owner, new HashSet<>()))
                error((method ? "Call " : "Field ") + owner + "." + name + desc);
            return;
        }
        if (Api.tracked(link.owner()) && (link.flags() & (ACC_PUBLIC | ACC_PROTECTED)) == 0)
            error("Inaccessible " + link.owner() + "." + name + desc);
        if (link.isStatic() != isStatic) error("Static mismatch " + owner + "." + name + desc);
    }
    private static boolean objectMember(String name, String desc) {
        return switch (name + desc) {
            case "getClass()Ljava/lang/Class;", "hashCode()I", "toString()Ljava/lang/String;", "equals(Ljava/lang/Object;)Z",
                "clone()Ljava/lang/Object;", "notify()V", "notifyAll()V", "wait()V", "wait(J)V", "wait(JI)V" -> true;
            default -> false;
        };
    }
    private boolean gameParent(String owner, Set<String> visited) {
        if (!visited.add(owner)) return false;
        var shape = api.type(owner);
        if (shape == null) return false;
        for (String p : shape.parents()) if (Api.tracked(p) || gameParent(p, visited)) return true;
        return false;
    }
    private boolean inheritedLibrary(String owner, String name, String desc, Set<String> visited) {
        if (!visited.add(owner)) return false;
        var shape = api.type(owner);
        if (shape == null) return false;
        for (String p : shape.parents()) {
            if (p.equals("java/lang/Object")) continue;
            if (p.startsWith("java/")) {
                try {
                    var type = Class.forName(p.replace('/', '.'), false, ClassLoader.getPlatformClassLoader());
                    for (var method : type.getMethods())
                        if (method.getName().equals(name) && Type.getMethodDescriptor(method).equals(desc)) return true;
                } catch (ClassNotFoundException | LinkageError ignored) {}
            } else if (inheritedLibrary(p, name, desc, visited)) return true;
        }
        return false;
    }
    private void constant(Object value) {
        if (value instanceof Handle h)
            symbol(h.getOwner(), h.getName(), h.getDesc(), h.getTag() == H_GETSTATIC || h.getTag() == H_PUTSTATIC || h.getTag() == H_INVOKESTATIC,
                    h.getTag() >= H_INVOKEVIRTUAL, h.isInterface());
        if (value instanceof ConstantDynamic d) {
            constant(d.getBootstrapMethod());
            for (int i = 0; i < d.getBootstrapMethodArgumentCount(); i++) constant(d.getBootstrapMethodArgument(i));
        }
    }
    void verify(byte[] code) {
        var reader = new ClassReader(code);
        at = reader.getClassName();
        ClassNode type = new ClassNode();
        reader.accept(new ClassRemapper(type, new Remapper() {
            @Override public String map(String name) {
                if (Api.tracked(name) && api.type(name) == null) error("Type " + name);
                return name;
            }
        }), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (type.superName != null && api.type(type.superName) != null && (api.type(type.superName).flags() & ACC_FINAL) != 0)
            error("Final parent " + type.superName);
        for (MethodNode m : type.methods) {
            at = type.name + "." + m.name;
            if (!m.name.startsWith("<") && type.superName != null && (m.access & ACC_STATIC) == 0) {
                var original = api.link(type.superName, m.name, m.desc);
                if (original != null && (original.flags() & ACC_FINAL) != 0 && (original.flags() & ACC_PRIVATE) == 0) error("Final override " + original.owner() + "." + m.name + m.desc);
            }
            for (var insn : m.instructions) {
                if (insn instanceof FieldInsnNode f)
                    symbol(f.owner, f.name, f.desc, f.getOpcode() == GETSTATIC || f.getOpcode() == PUTSTATIC, false, false);
                else if (insn instanceof MethodInsnNode c) symbol(c.owner, c.name, c.desc, c.getOpcode() == INVOKESTATIC, true, c.itf);
                else if (insn instanceof LdcInsnNode literal) constant(literal.cst);
                else if (insn instanceof InvokeDynamicInsnNode indy) {
                    constant(indy.bsm);
                    for (Object arg : indy.bsmArgs) constant(arg);
                }
            }
        }
    }
}
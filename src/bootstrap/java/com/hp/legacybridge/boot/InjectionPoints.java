package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

/** 将旧版注入选择器改为当前命名空间。保留优先级、切片、捕获方式与注入数量要求。 */
final class InjectionPoints {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/";
    private final Api api;
    private final Names names;
    private final Set<String> errors;
    private final Map<String,String> refs;
    private final List<String> targets = new ArrayList<>();
    private final String mixin;
    private boolean pseudo;

    InjectionPoints(Api api, Names names, Set<String> errors, ClassNode node, Map<String,String> refs) {
        this.api = api; this.names = names; this.errors = errors; this.refs = refs; this.mixin = node.name;
    }
    private static List<AnnotationNode> combine(List<AnnotationNode> a, List<AnnotationNode> b) {
        if (a == null) return b == null ? List.of() : b;
        if (b == null) return a;
        var both = new ArrayList<>(a); both.addAll(b); return both;
    }
    private static boolean has(List<AnnotationNode> annotations, String name) {
        for (var a : annotations) if (a.desc.equals(MIXIN + name + ";")) return true;
        return false;
    }
    private static boolean explicitMapping(Object value) {
        if (value instanceof List<?> list) return list.stream().anyMatch(InjectionPoints::explicitMapping);
        if (!(value instanceof AnnotationNode annotation) || annotation.values == null) return false;
        for (int i=0;i<annotation.values.size();i+=2) {
            if ("remap".equals(annotation.values.get(i)) && Boolean.TRUE.equals(annotation.values.get(i+1))) return true;
            if (explicitMapping(annotation.values.get(i+1))) return true;
        }
        return false;
    }
    // 仅当整个混入明确禁用重映射，且没有方法或注入点单独启用时，允许省略引用映射表。
    static boolean independent(byte[] code) {
        var node = new ClassNode();
        new org.objectweb.asm.ClassReader(code).accept(node,org.objectweb.asm.ClassReader.SKIP_CODE
                | org.objectweb.asm.ClassReader.SKIP_FRAMES | org.objectweb.asm.ClassReader.SKIP_DEBUG);
        var annotations = combine(node.visibleAnnotations,node.invisibleAnnotations);
        boolean disabled = false;
        for (var a : annotations) {
            if (!a.desc.equals(MIXIN + "Mixin;") || a.values == null) continue;
            for (int i=0;i<a.values.size();i+=2)
                if ("remap".equals(a.values.get(i)) && Boolean.FALSE.equals(a.values.get(i+1))) disabled = true;
        }
        if (!disabled || explicitMapping(annotations)) return false;
        for (var m : node.methods) if (explicitMapping(combine(m.visibleAnnotations,m.invisibleAnnotations))) return false;
        for (var f : node.fields) if (explicitMapping(combine(f.visibleAnnotations,f.invisibleAnnotations))) return false;
        return true;
    }
    static boolean present(ClassNode node) {
        return has(combine(node.visibleAnnotations, node.invisibleAnnotations), "Mixin");
    }
    void apply(ClassNode node) {
        var annotations = combine(node.visibleAnnotations, node.invisibleAnnotations);
        pseudo = has(annotations, "Pseudo");
        for (var a : annotations) {
            if (!a.desc.equals(MIXIN + "Mixin;") || a.values == null) continue;
            for (int i = 0; i < a.values.size(); i += 2) {
                String key = (String) a.values.get(i);
                if (!(a.values.get(i + 1) instanceof List<?> values)) continue;
                if (key.equals("value")) for (var val : values) if (val instanceof Type target) targets.add(target.getInternalName());
                if (!key.equals("targets")) continue;
                List<String> rewritten = new ArrayList<>();
                for (var value : values) {
                    String mapped = names.map(refs.getOrDefault(value.toString(), value.toString()).replace('.', '/'));
                    if (mapped.startsWith("L") && mapped.endsWith(";")) mapped = mapped.substring(1, mapped.length() - 1);
                    targets.add(mapped);
                    rewritten.add(mapped.replace('/', '.'));
                }
                a.values.set(i + 1, rewritten);
            }
        }
        for (String target : targets)
            if (Api.tracked(target) && api.type(target) == null && !pseudo) errors.add("Missing Mixin target " + target);
        for (var f : node.fields) {
            var a = combine(f.visibleAnnotations, f.invisibleAnnotations);
            if (has(a,"Shadow")) verify(null, f.name, f.desc, false);
        }
        for (var method : node.methods) {
            var list = combine(method.visibleAnnotations, method.invisibleAnnotations);
            if (has(list,"Shadow") || has(list,"Overwrite")) {
                String name = method.name.startsWith("shadow$") ? method.name.substring(7) : method.name;
                verify(null, name, method.desc, true);
            }
            for (var annotation : list) convert(annotation);
        }
    }
    private void convert(AnnotationNode annotation) {
        if (annotation.values == null || !(annotation.desc.startsWith(MIXIN)
                || annotation.desc.startsWith("Lcom/llamalad7/mixinextras/"))) return;
        boolean access = annotation.desc.endsWith("/Accessor;") || annotation.desc.endsWith("/Invoker;");
        for (int i = 0; i < annotation.values.size(); i += 2) {
            String key = (String) annotation.values.get(i);
            boolean relevant = key.equals("method") || key.equals("target") || access && key.equals("value");
            annotation.values.set(i + 1, handle(annotation.values.get(i + 1), relevant, access, key.equals("method")));
        }
    }
    private Object handle(Object value, boolean selector, boolean access, boolean ownMethod) {
        if (value instanceof AnnotationNode child) convert(child);
        else if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>();
            for (Object entry : list) out.add(handle(entry, selector, access, ownMethod));
            return out;
        } else if (selector && value instanceof String s && !s.isBlank()) {
            String mapped = refs.getOrDefault(s, s).strip().replace(" ", "").replace("\t","");
            if (mapped.startsWith("@") || mapped.startsWith("/")) return mapped;
            String owner = null;
            if (mapped.startsWith("L") && mapped.indexOf(';') > 0 && (mapped.indexOf('(') < 0 || mapped.indexOf(';') < mapped.indexOf('('))) {
                int split = mapped.indexOf(';');
                owner = names.map(mapped.substring(1, split).replace('.', '/'));
                mapped = mapped.substring(split + 1);
            }
            if (mapped.indexOf('(') != mapped.lastIndexOf('(')) {
                errors.add("Unsupported Mixin selector " + mixin + "." + mapped);
                return s;
            }
            int location = mapped.indexOf('(');
            boolean method = location >= 0;
            if (!method) location = mapped.indexOf(':');
            if (location < 0 && owner == null && (mapped.contains("/") || mapped.contains("."))) {
                String target = names.map(mapped.replace('.', '/'));
                return mapped.contains("/") ? target : target.replace('/', '.');
            }
            String raw = location < 0 ? mapped : mapped.substring(0, location);
            String name = api.rename(raw);
            String desc = location < 0 ? "" : method ? names.mapMethodDesc(mapped.substring(location)) : names.mapDesc(mapped.substring(location + 1));
            if (name.startsWith("m_") || name.startsWith("f_")) errors.add("Unresolved Mixin selector " + mixin + "." + name);
            if (!desc.isEmpty() || ownMethod || access) verify(owner, name, desc, method || ownMethod);
            if (access) return name;
            return (owner == null ? "" : "L" + owner + ";") + name + (location < 0 ? "" : method ? desc : ":" + desc);
        }
        return value;
    }
    private void verify(String one, String name, String desc, boolean method) {
        if (name.contains("*") || name.contains("{") || name.equals("<clinit>") || name.isEmpty()) return;
        for (String target : one == null ? targets : List.of(one)) {
            if (!Api.tracked(target)) continue;
            var shape = api.type(target);
            if (shape == null && pseudo) continue;
            if (shape != null && !desc.isEmpty() && api.link(target, name, desc) != null) continue;
            if (shape != null && desc.isEmpty() && hasName(target, name, method, new HashSet<>())) continue;
            errors.add("Missing Mixin member " + target + "." + name + desc);
        }
    }
    private boolean hasName(String type, String name, boolean method, Set<String> checked) {
        if (!checked.add(type)) return false;
        var shape = api.type(type);
        if (shape == null) return false;
        String key = name + (method ? "(" : ":");
        for (var entry : shape.entries().keySet()) if (entry.startsWith(key)) return true;
        for (String parent : shape.parents()) if (hasName(parent, name, method, checked)) return true;
        return false;
    }
}
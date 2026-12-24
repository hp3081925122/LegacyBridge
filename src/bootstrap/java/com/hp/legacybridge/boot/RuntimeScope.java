package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static com.hp.legacybridge.boot.Api.*;

/** 只有开发期的数据生成器可以延迟检查。运行期直接引用、父类、回调、方法句柄或反射类名都会恢复硬检查。 */
final class RuntimeScope {
    private final Api api;
    private final Set<String> tools = new HashSet<>();
    private final Set<String> live = new HashSet<>();
    private final Map<String,Set<String>> edges = new HashMap<>();
    private final Map<String,Set<String>> separate = new TreeMap<>();
    private final Set<String> errors;
    private boolean ready;
    RuntimeScope(Api api, Set<String> errors) { this.api = api; this.errors = errors; }

    void prepare(Set<String> own) {
        if (ready) return;
        ready = true;
        if (Boolean.getBoolean("legacybridge.strictDatagen")) return;
        for (var name : own) {
            var shape = api.type(name);
            if (shape != null && !shape.parents().isEmpty() && PuzzlesCalls.legacyGenerator(shape.parents().getFirst()))
                tools.add(name);
            if (api.inherits(name,MC + "data/DataProvider") || api.inherits(name,MC + "data/loot/LootTableSubProvider"))
                tools.add(name);
        }
    }
    Set<String> problems(String name) {
        return tools.contains(name) ? separate.computeIfAbsent(name,x -> new TreeSet<>()) : errors;
    }
    private void link(String from,String target) {
        if (target == null || !tools.contains(target)) return;
        if (tools.contains(from)) edges.computeIfAbsent(from,k -> new HashSet<>()).add(target);
        else live.add(target);
    }
    private void desc(String from, String desc) {
        if (desc == null) return;
        int i = 0;
        while ((i = desc.indexOf('L',i)) >= 0) {
            int end = desc.indexOf(';',++i);
            if (end < 0) break;
            link(from,desc.substring(i,end));
            i = end + 1;
        }
    }
    private void ref(String from, Object value) {
        if (value instanceof Handle h) { link(from,h.getOwner()); desc(from,h.getDesc()); }
        else if (value instanceof Type t) desc(from,t.getDescriptor());
        else if (value instanceof String s) link(from,s.replace('.','/'));
        else if (value instanceof ConstantDynamic c) {
            ref(from,c.getBootstrapMethod());
            for (int i=0;i<c.getBootstrapMethodArgumentCount();i++) ref(from,c.getBootstrapMethodArgument(i));
        }
    }
    void visit(ClassNode node) {
        // 旧数据生成器没有运行时替代品。沿用可达性判断，严格模式或运行期可达时仍阻止加载。
        if (PuzzlesCalls.legacyGenerator(node.superName))
            problems(node.name).add("Unsupported Puzzles Lib data provider " + node.superName);
        if (tools.isEmpty()) return;
        String from = node.name;
        if (tools.contains(from) && (InjectionPoints.present(node) || node.visibleAnnotations != null && node.visibleAnnotations.stream()
                .anyMatch(n -> n.desc.equals("L" + Names.EVENT_SUB + ";") || n.desc.equals("L" + NEO + "fml/common/Mod;")))) live.add(from);
        link(from,node.superName);
        node.interfaces.forEach(parent -> link(from,parent));
        for (var f : node.fields) { desc(from,f.desc); ref(from,f.value); }
        for (var m : node.methods) {
            if (m.desc.equals("(L" + NF + "data/event/GatherDataEvent;)V")) continue;
            desc(from,m.desc);
            for (var ins : m.instructions) {
                if (ins instanceof MethodInsnNode call) { link(from,call.owner); desc(from,call.desc); }
                else if (ins instanceof FieldInsnNode f) { link(from,f.owner); desc(from,f.desc); }
                else if (ins instanceof TypeInsnNode t) link(from,t.desc);
                else if (ins instanceof LdcInsnNode c) ref(from,c.cst);
                else if (ins instanceof InvokeDynamicInsnNode d) {
                    desc(from,d.desc);
                    ref(from,d.bsm);
                    for (var v : d.bsmArgs) ref(from,v);
                }
            }
        }
    }
    void finish(Map<String,String> locations) {
        var pending = new ArrayDeque<>(live);
        while (!pending.isEmpty()) for (var target : edges.getOrDefault(pending.remove(),Set.of()))
            if (live.add(target)) pending.add(target);
        for (var item : separate.entrySet()) {
            if (live.contains(item.getKey())) errors.addAll(item.getValue());
            else if (!item.getValue().isEmpty()) locations.put("DATAGEN " + item.getKey(), String.join(" | ",item.getValue()));
        }
    }
}
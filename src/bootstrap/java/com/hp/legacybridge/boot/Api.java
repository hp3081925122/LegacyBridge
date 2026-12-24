package com.hp.legacybridge.boot;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import static org.objectweb.asm.Opcodes.*;

/** 仅记录可链接符号与类型关系。发现阶段绝不初始化游戏类。 */
public final class Api {
    public static final String RESOURCE = "/META-INF/legacybridge/symbols.bin";
    private static final int FORMAT = 0x4c420102;
    public static final String MC = "net/minecraft/";
    public static final String NEO = "net/neoforged/";
    public static final String NF = NEO + "neoforge/";
    public static final String LIB = "com/hp/legacybridge/runtime/";
    public static final String FG = "net/minecraftforge/";
    public record Shape(int flags, List<String> parents, Map<String, Integer> entries) {
        public boolean isInterface() { return (flags & ACC_INTERFACE) != 0; }
    }
    public record Link(String owner, int flags) {
        public boolean isStatic() { return (flags & ACC_STATIC) != 0; }
    }
    private final Api parent;
    private final java.util.function.Function<String,Shape> resolver;
    private final Map<String, Shape> types = new HashMap<>();
    private final Map<String, String> names;
    private final Map<String, String> previousOverrides;

    public Api() {
        parent = null;
        resolver = null;
        names = new HashMap<>();
        previousOverrides = new HashMap<>();
    }
    public Api(Api parent) { this(parent,null); }
    Api(Api parent,java.util.function.Function<String,Shape> resolver) {
        this.parent = parent;
        this.resolver=resolver;
        names = parent.names;
        previousOverrides = parent.previousOverrides;
    }
    public void addName(String number, String name) {
        String other = names.putIfAbsent(number, name);
        if (other != null && !other.equals(name)) throw new IllegalStateException("Ambiguous SRG symbol " + number);
    }
    public void addOverride(String key, String owner) { previousOverrides.putIfAbsent(key, owner); }
    public String oldDeclaration(String name, String desc) { return previousOverrides.get(name + desc); }
    public String rename(String name) { return names.getOrDefault(name, name); }
    public int aliases() { return names.size(); }
    public int size() { return types.size(); }
    public Set<String> keys() { return Collections.unmodifiableSet(types.keySet()); }
    public Shape type(String id) {
        var shape = types.get(id);
        if (shape==null && parent!=null) shape=parent.type(id);
        if (shape==null && resolver!=null && id!=null) {
            shape=resolver.apply(id);
            if (shape!=null) types.put(id,shape);
        }
        return shape;
    }
    public static boolean tracked(String name) {
        return name.startsWith(MC) || name.startsWith(NEO) || name.startsWith(FG)
                || name.startsWith("com/mojang/blaze3d/") || name.startsWith("com/mojang/math/")
                || name.startsWith("com/mojang/serialization/") || name.startsWith("com/mojang/brigadier/")
                || name.startsWith("net/darkhax/bookshelf/api/")
                || name.startsWith("com/mojang/datafixers/") || name.startsWith(LIB);
    }
    public boolean inherits(String from, String to) {
        if (from == null) return false;
        if (from.equals(to) || "java/lang/Object".equals(to)) return true;
        var shape = type(from);
        if (shape == null) return false;
        return inherits(shape, to, new HashSet<>());
    }
    private boolean inherits(Shape shape, String to, Set<String> seen) {
        if (shape.parents.contains(to)) return true;
        for (String p : shape.parents) {
            var node = type(p);
            if (node != null && seen.add(p) && inherits(node, to, seen)) return true;
        }
        return false;
    }
    public Link link(String owner, String name, String desc) {
        String key = name + (desc.startsWith("(") ? "" : ":") + desc;
        return find(owner, key, name.equals("<init>"), new HashSet<>());
    }
    private Link find(String owner, String key, boolean constructor, Set<String> visited) {
        if (!visited.add(owner)) return null;
        Shape shape = type(owner);
        if (shape == null) return null;
        Integer flags = shape.entries.get(key);
        if (flags != null) return new Link(owner, flags);
        if (!constructor) for (String p : shape.parents) {
            var match = find(p, key, false, visited);
            if (match != null) return match;
        }
        return null;
    }
    public static Shape describe(ClassReader reader, boolean includePrivate) {
        return describe(reader, includePrivate, null, null);
    }
    static Shape describe(ClassReader reader, boolean includePrivate, Remapper mapper, Set<String> errors) {
        List<String> supers = new ArrayList<>();
        if (reader.getSuperName() != null) supers.add(reader.getSuperName());
        Collections.addAll(supers, reader.getInterfaces());
        Map<String, Integer> members = new HashMap<>();
        ClassVisitor membersOnly = new ClassVisitor(ASM9) {
            private void add(String key, int flags) {
                if (members.put(key, flags) != null && errors != null) errors.add("Conflicting member " + reader.getClassName() + "." + key);
            }
            @Override public FieldVisitor visitField(int flags, String name, String desc, String sig, Object value) {
                if (includePrivate || (flags & (ACC_PUBLIC | ACC_PROTECTED)) != 0) add(name + ":" + desc, flags);
                return null;
            }
            @Override public MethodVisitor visitMethod(int flags, String name, String desc, String sig, String[] exceptions) {
                if (includePrivate || (flags & (ACC_PUBLIC | ACC_PROTECTED)) != 0) add(name + desc, flags);
                return null;
            }
        };
        // Kotlin 的字段名也可能包含括号，由 ASM 分别读取字段名与描述符。
        if (mapper != null) {
            supers.replaceAll(mapper::mapType);
            membersOnly = new ClassRemapper(membersOnly, mapper);
        }
        reader.accept(membersOnly, ClassReader.SKIP_CODE | ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        return new Shape(reader.getAccess(), supers, members);
    }
    public void add(String name, Shape shape) { types.put(name, shape); }
    public void addClass(byte[] code, boolean own) {
        ClassReader cr = new ClassReader(code);
        add(cr.getClassName(), describe(cr, own));
    }
    public static Api read() throws IOException {
        Api api = new Api();
        try (InputStream raw = Api.class.getResourceAsStream(RESOURCE)) {
            if (raw == null) throw new IOException("Missing compatibility symbol index");
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))) {
                if (in.readInt() != FORMAT) throw new IOException("Incompatible symbol index");
                List<String> pool = new ArrayList<>();
                for (int i = in.readInt(); i > 0; i--) pool.add(in.readUTF());
                for (int i = in.readInt(); i > 0; i--) api.addName(in.readUTF(), pool.get(in.readInt()));
                for (int i = in.readInt(); i > 0; i--) api.addOverride(in.readUTF(), pool.get(in.readInt()));
                for (int i = in.readInt(); i > 0; i--) {
                    String id = pool.get(in.readInt());
                    int flags = in.readInt();
                    List<String> parents = new ArrayList<>();
                    for (int p = in.readUnsignedShort(); p > 0; p--) parents.add(pool.get(in.readInt()));
                    var entries = new HashMap<String,Integer>();
                    for (int n = in.readInt(); n > 0; n--) entries.put(pool.get(in.readInt()), in.readInt());
                    api.add(id, new Shape(flags, parents, entries));
                }
                if (in.read() != -1) throw new IOException("Unexpected index tail");
            }
        }
        return api;
    }
    public void write(OutputStream raw) throws IOException {
        Map<String,Integer> pool = new TreeMap<>();
        for (var type : types.entrySet()) {
            pool.put(type.getKey(), 0);
            for (String key : type.getValue().entries.keySet()) pool.put(key, 0);
            for (String key : type.getValue().parents) pool.put(key, 0);
        }
        for (String value : names.values()) pool.put(value, 0);
        for (String value : previousOverrides.values()) pool.put(value, 0);
        try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(raw)))) {
            out.writeInt(FORMAT);
            out.writeInt(pool.size());
            int next = 0;
            for (var entry : pool.entrySet()) { entry.setValue(next++); out.writeUTF(entry.getKey()); }
            for (var table : List.of(names, previousOverrides)) {
                out.writeInt(table.size());
                for (String key : new TreeSet<>(table.keySet())) {
                    out.writeUTF(key); out.writeInt(pool.get(table.get(key)));
                }
            }
            out.writeInt(types.size());
            for (var id : new TreeSet<>(types.keySet())) {
                var type = types.get(id);
                out.writeInt(pool.get(id)); out.writeInt(type.flags);
                out.writeShort(type.parents.size());
                for (String p : type.parents) out.writeInt(pool.get(p));
                out.writeInt(type.entries.size());
                for (var key : new TreeSet<>(type.entries.keySet())) {
                    out.writeInt(pool.get(key)); out.writeInt(type.entries.get(key));
                }
            }
        }
    }
}
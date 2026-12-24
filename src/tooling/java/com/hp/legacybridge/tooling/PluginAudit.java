package com.hp.legacybridge.tooling;

import com.hp.legacybridge.boot.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** 仅解析用户本机样本的类文件，分别报告前置公共 API、内部实现和其他未适配的游戏调用。 */
public final class PluginAudit {
    private final String root;
    private final String api;
    private final String plugin;
    private final String marker;
    private PluginAudit(String target) {
        if (target.equals("jei")) {
            root = "mezz/jei/";
            plugin = "IModPlugin";
            marker = "JeiPlugin";
        } else if (target.equals("jade")) {
            root = "snownee/jade/";
            plugin = "IWailaPlugin";
            marker = "WailaPlugin";
        } else if (target.equals("curios")) {
            root = "top/theillusivec4/curios/";
            plugin = "type/capability/ICurioItem";
            marker = null;
        } else if (target.equals("cloth_config")) {
            root = "me/shedaniel/";
            plugin = "clothconfig2/api/ConfigBuilder";
            marker = null;
        } else if (target.equals("bookshelf")) {
            root = "net/darkhax/bookshelf/";
            plugin = "common/api/service/Services";
            marker = null;
        } else if (target.equals("puzzleslib")) {
            root = "fuzs/puzzleslib/";
            plugin = "core/v1/ModConstructor";
            marker = null;
        } else if (target.equals("balm")) {
            root = "net/blay09/mods/balm/";
            plugin = "Balm";
            marker = null;
        } else if (target.equals("architectury")) {
            root = "dev/architectury/";
            plugin = "platform/Platform";
            marker = null;
        } else if (target.equals("geckolib")) {
            root = "software/bernie/geckolib/";
            plugin = "animatable/GeoAnimatable";
            marker = null;
        } else throw new IllegalArgumentException("Unknown plugin API " + target);
        api = target.equals("geckolib") || target.equals("architectury") || target.equals("bookshelf") || target.equals("cloth_config") ? root : root + "api/";
    }
    private final Api platform = load();
    private final Set<String> unsupported = new TreeSet<>(), internal = new TreeSet<>();
    private static Api load() {
        try { return Api.read(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private boolean belongs(String owner) {
        return root.equals("me/shedaniel/") ? ClothConfigTypes.owns(owner) : owner.startsWith(root);
    }
    private void readTarget(Path target) throws IOException {
        try (var zip = new ZipFile(target.toFile())) {
            for (var e : Collections.list(zip.entries())) {
                if (belongs(e.getName()) && e.getName().endsWith(".class")) platform.addClass(Archive.bytes(zip,e),false);
            }
        }
        if (platform.type(api + plugin) == null) throw new IOException("Missing target API");
    }
    private void check(String owner,String name,String desc) {
        if (!belongs(owner)) return;
        if (platform.link(owner,name,desc) != null) return;
        // 动画队列的部分操作继承自标准库，标准库不在游戏符号索引内。
        if (platform.inherits(owner,"java/util/LinkedList") && Arrays.stream(LinkedList.class.getMethods())
                .anyMatch(m -> m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc))) return;
        if (root.equals("fuzs/puzzleslib/") && platform.inherits(owner,"java/util/Collection")
                && Arrays.stream(Collection.class.getMethods()).anyMatch(m -> m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc))) return;
        if (root.equals("dev/architectury/")) {
            for (Class<?> type : List.of(Iterable.class, java.util.function.Supplier.class,
                    java.util.function.IntSupplier.class, java.util.function.IntConsumer.class)) {
                if (platform.inherits(owner, Type.getInternalName(type)) && Arrays.stream(type.getMethods())
                        .anyMatch(m -> m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc))) return;
            }
            if (platform.inherits(owner, "it/unimi/dsi/fastutil/ints/IntConsumer")
                    && name.equals("accept") && desc.equals("(I)V")) return;
        }
        if (name.equals("name") && desc.equals("()Ljava/lang/String;") && platform.inherits(owner,"java/lang/Enum")) return;
        if (name.equals("ordinal") && desc.equals("()I") && platform.inherits(owner,"java/lang/Enum")) return;
        (owner.startsWith(api) ? unsupported : internal).add(owner + "." + name + desc);
    }
    private void handle(Object value) {
        if (value instanceof Handle h) check(h.getOwner(),h.getName(),h.getDesc());
    }
    private boolean checkClass(byte[] code) throws AnalyzerException {
        var node = new ClassNode();
        new ClassReader(code).accept(node,ClassReader.SKIP_DEBUG);
        for (var m : node.methods) {
            new Analyzer<>(new BasicVerifier()).analyze(node.name,m);
            for (var i : m.instructions) {
                if (i instanceof MethodInsnNode call) check(call.owner,call.name,call.desc);
                else if (i instanceof FieldInsnNode f) check(f.owner,f.name,f.desc);
                else if (i instanceof InvokeDynamicInsnNode indy) for (var arg : indy.bsmArgs) handle(arg);
                else if (i instanceof LdcInsnNode ldc) handle(ldc.cst);
            }
        }
        if (root.equals("dev/architectury/") || root.equals("me/shedaniel/")
                || root.equals("net/blay09/mods/balm/") || root.equals("net/darkhax/bookshelf/") || root.equals("fuzs/puzzleslib/")) return true;
        if (root.equals(api)) return node.interfaces.stream().anyMatch(i -> platform.inherits(i,api + plugin))
                || platform.inherits(node.superName,api + plugin);
        if (marker == null) return platform.inherits(node.name,api + plugin) || node.interfaces.contains(api + plugin)
                || node.interfaces.contains(api + "type/capability/ICurio");
        return annotated(node.visibleAnnotations) || annotated(node.invisibleAnnotations);
    }
    private boolean annotated(List<AnnotationNode> annotations) {
        return annotations != null && annotations.stream().anyMatch(a -> a.desc.equals("L" + api + marker + ";"));
    }
    private void audit(Path path) throws Exception {
        var errors = new TreeSet<String>();
        var tr = new Translator(platform,errors);
        int classes=0, plugins=0;
        unsupported.clear();
        internal.clear();
        try (var zip = new ZipFile(path.toFile())) {
            var pending = new ArrayList<byte[]>();
            boolean cloth = root.equals("me/shedaniel/");
            boolean complete = cloth || root.equals("net/blay09/mods/balm/") || root.equals("net/darkhax/bookshelf/") || root.equals("fuzs/puzzleslib/");
            if (complete) {
                // 配置界面可能使用模组自带的按钮父类，还要应用原包声明的访问转换规则。
                var input = Archive.inspect(path);
                if (input != null) tr.inspect(input, zip);
            }
            for (var e : Collections.list(zip.entries())) {
                if (!e.getName().endsWith(".class") || belongs(e.getName())) continue;
                byte[] source = Archive.bytes(zip,e);
                String constants = new String(source, java.nio.charset.StandardCharsets.ISO_8859_1);
                boolean referenced = cloth ? ClothConfigTypes.referenced(constants) : constants.contains(root);
                if (complete || referenced) tr.declare(e.getName(),source);
                if (referenced) pending.add(source);
            }
            var translated = pending.stream().map(tr::translate).toList();
            for (var code : translated) {
                classes++;
                if (checkClass(code)) plugins++;
                tr.check(code);
            }
            if (root.equals("net/darkhax/bookshelf/") || root.equals("fuzs/puzzleslib/")) tr.finish();
        }
        System.out.println(path.getFileName()+"\t"+classes+"\t"+plugins+"\t"+unsupported.size()+"\t"+internal.size()+"\t"+errors.size()
                +"\t"+String.join(" | ",unsupported)+"\t"+String.join(" | ",internal)+"\t"+String.join(" | ",errors));
    }
    public static void main(String[] args) throws Exception {
        var tool = new PluginAudit(args.length > 2 ? args[2] : "jei");
        tool.readTarget(Path.of(args[0]));
        System.out.println("jar\tclasses\tplugins\tapi\tinternal\tother\tapiDetails\tinternalDetails\totherDetails");
        for (String path : Files.readAllLines(Path.of(args[1]))) if (!path.isBlank()) tool.audit(Path.of(path));
    }
}

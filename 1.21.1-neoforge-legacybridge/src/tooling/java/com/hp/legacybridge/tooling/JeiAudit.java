package com.hp.legacybridge.tooling;

import com.hp.legacybridge.boot.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.*;

/** 仅解析用户本机样本的类文件，分别报告 JEI 公共 API、内部实现和其他未适配的游戏调用。 */
public final class JeiAudit {
    private static final String ROOT = "mezz/jei/";
    private static final String API = ROOT + "api/";
    private final Api platform = load();
    private final Set<String> unsupported = new TreeSet<>(), internal = new TreeSet<>();
    private static Api load() {
        try { return Api.read(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }
    private void readTarget(Path target) throws IOException {
        try (var zip = new ZipFile(target.toFile())) {
            for (var e : Collections.list(zip.entries())) {
                if (e.getName().startsWith(ROOT) && e.getName().endsWith(".class")) platform.addClass(Archive.bytes(zip,e),false);
            }
        }
        if (platform.type(API + "IModPlugin") == null) throw new IOException("Missing JEI API");
    }
    private void check(String owner,String name,String desc) {
        if (!owner.startsWith(ROOT)) return;
        if (platform.link(owner,name,desc) != null) return;
        if (name.equals("ordinal") && desc.equals("()I") && platform.inherits(owner,"java/lang/Enum")) return;
        (owner.startsWith(API) ? unsupported : internal).add(owner + "." + name + desc);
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
        return annotated(node.visibleAnnotations) || annotated(node.invisibleAnnotations);
    }
    private static boolean annotated(List<AnnotationNode> annotations) {
        return annotations != null && annotations.stream().anyMatch(a -> a.desc.equals("L" + API + "JeiPlugin;"));
    }
    private void audit(Path path) throws Exception {
        var errors = new TreeSet<String>();
        var tr = new Translator(platform,errors);
        int classes=0, plugins=0;
        unsupported.clear();
        internal.clear();
        try (var zip = new ZipFile(path.toFile())) {
            var pending = new ArrayList<byte[]>();
            for (var e : Collections.list(zip.entries())) {
                if (!e.getName().endsWith(".class") || e.getName().startsWith(ROOT)) continue;
                byte[] source = Archive.bytes(zip,e);
                if (!new String(source,java.nio.charset.StandardCharsets.ISO_8859_1).contains(ROOT)) continue;
                tr.declare(e.getName(),source);
                pending.add(source);
            }
            var translated = pending.stream().map(tr::translate).toList();
            for (var code : translated) {
                classes++;
                if (checkClass(code)) plugins++;
                tr.check(code);
            }
        }
        System.out.println(path.getFileName()+"\t"+classes+"\t"+plugins+"\t"+unsupported.size()+"\t"+internal.size()+"\t"+errors.size()
                +"\t"+String.join(" | ",unsupported)+"\t"+String.join(" | ",internal)+"\t"+String.join(" | ",errors));
    }
    public static void main(String[] args) throws Exception {
        var tool = new JeiAudit();
        tool.readTarget(Path.of(args[0]));
        System.out.println("jar\tclasses\tplugins\tapi\tinternal\tother\tapiDetails\tinternalDetails\totherDetails");
        for (String path : Files.readAllLines(Path.of(args[1]))) if (!path.isBlank()) tool.audit(Path.of(path));
    }
}

package com.hp.legacybridge.boot;

import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;

/** 共享已选择的旧包的符号。只在遇到跨包引用时读取对应的类头，不初始化模组类。 */
public final class ClassCatalog implements AutoCloseable {
    private final Api base;
    private final Map<String,Path> locations=new HashMap<>();
    private final Set<String> conflicts=new HashSet<>();
    private final Map<Path,ZipFile> archives=new LinkedHashMap<>(16,0.75F,true);
    private int resolved;
    public ClassCatalog(Api base) { this.base=base; }

    public void index(Archive.Input input) throws IOException {
        if (input==null || !input.blockers().isEmpty()) return;
        Path path=input.file().toAbsolutePath().normalize();
        try (var zip=new ZipFile(path.toFile())) {
            var problems=new TreeSet<String>();
            Archive.validate(zip,problems);
            if (!problems.isEmpty()) return;
            for (var entries=zip.entries();entries.hasMoreElements();) {
                String file=entries.nextElement().getName();
                if (file.startsWith("META-INF/") || !file.endsWith(".class") || file.equals("module-info.class")) continue;
                String type=file.substring(0,file.length()-6);
                if (Api.tracked(type) || conflicts.contains(type)) continue;
                Path other=locations.putIfAbsent(type,path);
                if (other!=null && !other.equals(path)) {
                    // 重复的内嵌类交给加载器的模块规则，不按文件名顺序猜测归属。
                    locations.remove(type);
                    conflicts.add(type);
                }
            }
        }
    }
    public Api shared() { return locations.isEmpty() ? base : new Api(base,this::resolve); }
    public int resolved() { return resolved; }
    public int conflicts() { return conflicts.size(); }

    private Api.Shape resolve(String type) {
        var path=locations.get(type);
        if (path==null) return null;
        try {
            var zip=archives.get(path);
            if (zip==null) {
                if (archives.size()>=12) {
                    var it=archives.entrySet().iterator();
                    var previous=it.next().getValue();
                    it.remove();
                    previous.close();
                }
                zip=new ZipFile(path.toFile());
                archives.put(path,zip);
            }
            var entry=zip.getEntry(type+".class");
            if (entry==null) throw new IOException("Archive changed during discovery: "+path);
            byte[] bytes=Archive.bytes(zip,entry);
            var reader=new ClassReader(bytes);
            if (!reader.getClassName().equals(type)) throw new IOException("Incorrect class entry "+type+" in "+path);
            var mapper=new IntegrationNames(new Names(base));
            mapper.begin(bytes);
            resolved++;
            return Api.describe(reader,false,mapper,null);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot index "+type+" in "+path,ex);
        }
    }
    @Override public void close() throws IOException {
        IOException pending=null;
        for (var zip:archives.values()) try { zip.close(); }
        catch (IOException ex) {
            if (pending==null) pending=ex;
            else pending.addSuppressed(ex);
        }
        archives.clear();
        if (pending!=null) throw pending;
    }
}
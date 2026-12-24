package com.hp.legacybridge.boot;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.direct;
import static org.objectweb.asm.Opcodes.*;

/** 保留原生 Balm 的生命周期、网络分发与模型烘焙，只转换旧调用约定。 */
final class BalmCalls {
    static final String ROOT = "net/blay09/mods/balm/";
    private static final String API = ROOT + "api/", PACKETS = LIB + "balm/BalmPackets";
    private static final String BRIDGE = LIB + "balm/BalmBridge", CLIENT = LIB + "balm/BalmClientModels";
    private static final String PROVIDERS = ROOT + "neoforge/provider/NeoForgeBalmProviders";
    private static final String SYNC = API + "network/SyncConfigMessage";
    private static final String ID = "L" + MC + "resources/ResourceLocation;";
    private static final String TYPE = "L" + MC + "network/protocol/common/custom/CustomPacketPayload";
    private static final String CTX = "L" + API + "BalmRuntimeLoadContext;";
    private static final String FUNCTION = "Ljava/util/function/Function;";
    private static final Set<String> SEND = Set.of("sendTo","sendToAll","sendToServer","sendToTracking","reply");
    private BalmCalls() {}

    static void verifyProvider(ZipFile old, Path path) throws IOException {
        if (old.getEntry(ROOT + "forge/ForgeBalm.class") == null
                || old.stream().anyMatch(e -> e.getName().endsWith(".jar") && !e.getName().startsWith("META-INF/jarjar/kuma-api-forge-")))
            throw new IOException("Unrecognized embedded Balm distribution");
        try (var zip = new ZipFile(path.toFile())) {
            check(zip,API + "Balm","initialize","(Ljava/lang/String;" + CTX + "Ljava/lang/Runnable;)V");
            check(zip,ROOT + "neoforge/NeoForgeLoadContext","<init>","(L" + NEO + "bus/api/IEventBus;)V");
            check(zip,API + "network/BalmNetworking","sendToServer","(" + TYPE + ";)V");
            if (old.stream().anyMatch(e -> e.getName().startsWith("META-INF/jarjar/kuma-api-forge-"))
                    && zip.stream().noneMatch(e -> e.getName().startsWith("META-INF/jarjar/kuma-api-neoforge-") && e.getName().endsWith(".jar")))
                throw new IOException("Native Balm distribution lacks Kuma API");
        }
    }

    private static void check(ZipFile zip, String owner, String name, String desc) throws IOException {
        var entry = zip.getEntry(owner + ".class");
        if (entry != null) {
            var reader = new ClassReader(Archive.bytes(zip,entry));
            int flags = Api.describe(reader,false).entries().getOrDefault(name + desc,0);
            if (owner.equals(reader.getClassName()) && (flags & ACC_PUBLIC) != 0) return;
        }
        throw new IOException("Incompatible native Balm API: " + owner + "." + name);
    }

    static String map(String owner) {
        return owner.equals(ROOT + "forge/provider/ForgeBalmProviders") ? PROVIDERS : owner;
    }

    static void patch(Api api, ClassNode node) {
        for (var method : node.methods) {
            var list = method.instructions;
            boolean dynamic = false;
            for (var op : list.toArray()) {
                if (!(op instanceof MethodInsnNode call) || !call.owner.startsWith(ROOT)) continue;
                String owner = call.owner, name = call.name, desc = call.desc;
                if ((owner.equals(API + "Balm") || owner.equals(API + "client/BalmClient"))
                        && name.equals("initialize") && desc.equals("(Ljava/lang/String;Ljava/lang/Runnable;)V")) {
                    list.insertBefore(call, direct(BRIDGE, "context", "()" + CTX));
                    list.insertBefore(call, new InsnNode(SWAP));
                    call.desc = "(Ljava/lang/String;" + CTX + "Ljava/lang/Runnable;)V";
                } else if (owner.equals(API + "network/BalmNetworking")) {
                    if ((name.equals("registerClientboundPacket") || name.equals("registerServerboundPacket"))
                            && desc.startsWith("(" + ID)) redirect(api,call,PACKETS);
                    else if (SEND.contains(name) && desc.endsWith("Ljava/lang/Object;)V")) {
                        list.insertBefore(call, direct(PACKETS,"payload","(Ljava/lang/Object;)" + TYPE + ";"));
                        call.desc = desc.replace("Ljava/lang/Object;)V", TYPE + ";)V");
                    }
                } else if (owner.equals(SYNC) && name.equals("register") && desc.startsWith("(" + ID)) {
                    redirect(api,call,PACKETS);
                } else if (owner.equals(SYNC) && owner.equals(node.superName) && name.equals("<init>")
                        && desc.equals("(Ljava/lang/Object;)V")) {
                    // 父构造器尚未完成，不能对未初始化的 this 调用 getClass。
                    list.insertBefore(call,new LdcInsnNode(Type.getObjectType(node.name)));
                    list.insertBefore(call,direct(PACKETS,"configType","(Ljava/lang/Class;)" + TYPE + "$Type;"));
                    list.insertBefore(call,new InsnNode(SWAP));
                    call.desc = "(" + TYPE + "$Type;Ljava/lang/Object;)V";
                } else if (owner.equals(API + "item/BalmItems") && name.equals("registerCreativeModeTab")
                        && desc.startsWith("(" + ID + "Ljava/util/function/Supplier;)")) {
                    list.insertBefore(call,new InsnNode(SWAP));
                    call.desc = desc.replace(ID + "Ljava/util/function/Supplier;", "Ljava/util/function/Supplier;" + ID);
                } else if (owner.equals(API + "container/DefaultContainer") && (name.equals("serialize") || name.equals("deserialize"))
                        && api.link(owner,name,desc.replace(")",LookupCalls.ARG + ")")) != null) {
                    list.insertBefore(call,direct(LookupCalls.UTILS,"provider","()" + LookupCalls.ARG));
                    call.desc = desc.replace(")",LookupCalls.ARG + ")");
                } else if (owner.equals(PROVIDERS) && name.equals("register")) {
                    redirect(api,call,BRIDGE);
                } else if (owner.equals(API + "client/rendering/BalmModels") && desc.startsWith("(" + ID)
                        && (name.equals("loadDynamicModel") || name.equals("retexture"))) {
                    redirect(api,call,CLIENT);
                    dynamic |= name.equals("loadDynamicModel");
                } else if (owner.equals(ROOT + "mixin/ImageButtonAccessor") && name.equals("getResourceLocation") && desc.equals("()" + ID)) {
                    String sprites = MC + "client/gui/components/WidgetSprites";
                    call.name = "getSprites";
                    call.desc = "()L" + sprites + ";";
                    list.insert(call,direct(CLIENT,"legacyTexture","(L" + sprites + ";)" + ID));
                }
            }
            if (dynamic) captureSelectors(method);
        }
    }

    private static void redirect(Api api, MethodInsnNode call, String target) {
        String desc = call.getOpcode() == INVOKESTATIC ? call.desc : "(L" + call.owner + ";" + call.desc.substring(1);
        if (api.link(target,call.name,desc) == null) return;
        call.desc = desc;
        call.owner = target;
        call.itf = false;
        call.setOpcode(INVOKESTATIC);
    }

    /** 仅在模型注册时保存选择器捕获的资源名，避免逐帧扫描和反射。 */
    private static void captureSelectors(MethodNode method) {
        var list = method.instructions;
        for (var op : list.toArray()) {
            if (!(op instanceof InvokeDynamicInsnNode indy) || !indy.name.equals("apply")
                    || !indy.desc.endsWith(")" + FUNCTION) || indy.bsmArgs.length < 3
                    || !(indy.bsmArgs[2] instanceof Type type)
                    || !type.getDescriptor().equals("(L" + MC + "world/level/block/state/BlockState;)" + ID)) continue;
            var args = Type.getArgumentTypes(indy.desc);
            if (args.length == 0 || !Arrays.stream(args).allMatch(t -> t.getDescriptor().equals(ID))) continue;
            int start = method.maxLocals;
            method.maxLocals += args.length;
            for (int i=args.length-1; i>=0; i--) list.insertBefore(indy,new VarInsnNode(ASTORE,start+i));
            for (int i=0; i<args.length; i++) list.insertBefore(indy,new VarInsnNode(ALOAD,start+i));
            var code = new InsnList();
            code.add(new LdcInsnNode(args.length));
            code.add(new TypeInsnNode(ANEWARRAY, MC+"resources/ResourceLocation"));
            for (int i=0; i<args.length; i++) {
                code.add(new InsnNode(DUP));
                code.add(new LdcInsnNode(i));
                code.add(new VarInsnNode(ALOAD,start+i));
                code.add(new InsnNode(AASTORE));
            }
            code.add(direct(CLIENT,"selector","(" + FUNCTION + "[" + ID + ")" + FUNCTION));
            list.insert(indy,code);
        }
    }
}

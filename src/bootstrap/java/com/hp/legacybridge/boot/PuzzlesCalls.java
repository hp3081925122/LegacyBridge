package com.hp.legacybridge.boot;

import java.util.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import static com.hp.legacybridge.boot.Api.*;
import static org.objectweb.asm.Opcodes.*;

/** 仅转换旧 Puzzles Lib 调用方，保留原生前置的事件与注册流程。 */
final class PuzzlesCalls {
    static final String ROOT = "fuzs/puzzleslib/";
    private static final String API = ROOT + "api/", RUNTIME = LIB + "puzzles/";
    private static final String CORE = API + "core/v1/", CLIENT = RUNTIME + "PuzzlesClient", HOOKS = RUNTIME + "PuzzlesHooks";
    private static final String NET = API + "network/v3/", NETWORK = RUNTIME + "PuzzlesNetwork";
    private static final String REGISTRY = RUNTIME + "PuzzlesRegistry", STAGE = HOOKS + "$Stage";
    private static final String CONFIG = API + "config/v3/", CONTAINER = API + "container/v1/ListBackedContainer";
    private static final Map<String,String> TYPES = Map.ofEntries(
            Map.entry(API + "capability/v2/CapabilityController", RUNTIME + "PuzzlesCapabilities"),
            Map.entry(API + "capability/v2/ForgeCapabilityHelper", RUNTIME + "PuzzlesCapabilities$Forge"),
            Map.entry(API + "capability/v2/data/CapabilityKey", RUNTIME + "PuzzlesCapabilities$Key"),
            Map.entry(API + "capability/v2/data/CapabilityComponent", RUNTIME + "PuzzlesCapabilities$Component"),
            Map.entry(API + "init/v2/RegistryManager", REGISTRY),
            Map.entry(API + "init/v2/RegistryReference", REGISTRY + "$Ref"),
            Map.entry(API + "init/v2/builder/PoiTypeBuilder", REGISTRY + "$Poi"),
            Map.entry(API + "network/v2/MessageDirection", NETWORK + "$Direction"),
            Map.entry(API + "network/v2/NetworkHandlerV2", NETWORK),
            Map.entry(NET + "NetworkHandlerV3", NET + "NetworkHandler"),
            Map.entry(NET + "NetworkHandlerV3$Builder", NET + "NetworkHandler$Builder"),
            Map.entry(API + "container/v1/ContainerImpl", CONTAINER),
            Map.entry(CORE + "context/ModLifecycleContext", STAGE),
            Map.entry(API + "client/event/v1/InteractionInputEvents", CLIENT),
            Map.entry(API + "client/event/v1/InteractionInputEvents$Attack", CLIENT + "$Attack"),
            Map.entry(API + "client/event/v1/ItemTooltipCallback", CLIENT + "$Tooltip"),
            Map.entry(API + "event/v1/entity/player/AnvilRepairCallback", HOOKS + "$Anvil"));
    private PuzzlesCalls() {}

    static void verifyProvider(ZipFile old, Path path) throws IOException {
        if (old.getEntry(ROOT + "impl/core/ForgeModConstructor.class") == null ||
                old.stream().anyMatch(e -> e.getName().endsWith(".jar")
                        && !e.getName().startsWith("META-INF/jarjar/puzzlesaccessapi-forge-")
                        && !e.getName().startsWith("META-INF/jarjar/mixinextras-forge-")))
            throw new IOException("Unrecognized embedded Puzzles Lib");
        try (var zip = new ZipFile(path.toFile())) {
            String manager = API + "init/v3/registry/RegistryManager";
            check(zip,manager,"from(Ljava/lang/String;)L" + manager + ";");
            check(zip,NET + "NetworkHandler$Builder","registerLegacyClientbound(Ljava/lang/Class;Ljava/util/function/Supplier;)L"
                    + NET + "NetworkHandler$Builder;");
            check(zip,CORE + "ModConstructor","construct(Ljava/lang/String;Ljava/util/function/Supplier;)V");
        }
    }

    private static void check(ZipFile zip, String owner, String method) throws IOException {
        var entry = zip.getEntry(owner + ".class");
        if (entry != null) {
            var reader = new ClassReader(Archive.bytes(zip,entry));
            if (reader.getClassName().equals(owner) && (Api.describe(reader,false).entries().getOrDefault(method,0) & ACC_PUBLIC) != 0)
                return;
        }
        throw new IOException("Incompatible native Puzzles Lib API " + owner + "." + method);
    }

    static String map(String name) { return TYPES.getOrDefault(name,name); }

    private static final Set<String> GENERATORS = Set.of("AbstractLanguageProvider","AbstractLootProvider$Blocks",
            "AbstractModelProvider","AbstractRecipeProvider","AbstractSoundDefinitionProvider",
            "AbstractSpriteSourceProvider","AbstractTagProvider$Blocks","AbstractTagProvider$EntityTypes","AbstractTagProvider$Items");

    static boolean legacyGenerator(String name) {
        String prefix = API + "data/v1/";
        return name != null && name.startsWith(prefix) && GENERATORS.contains(name.substring(prefix.length()));
    }

    static String method(String owner, String name, String desc) {
        if (owner.equals(CONFIG + "ConfigDataHolder") && name.equals("accept")) return "addCallback";
        if (owner.equals(CORE + "ModLoaderEnvironment") && name.equals("isModLoadedSafe")) return "isModLoaded";
        if (owner.equals(API + "container/v1/ContainerImpl") && name.equals("getItems")) return "getContainerItems";
        return name;
    }

    static String field(String owner, String name) {
        if (owner.equals(CORE + "ModLoader") && name.equals("FORGE")) return "NEOFORGE";
        if (owner.equals(CORE + "ContentRegistrationFlags") && name.equals("COPY_TAG_RECIPES")) return "COPY_RECIPES";
        return name;
    }

    static void patch(Api api, ClassNode node, List<MethodNode> generated) {
        boolean container = node.interfaces.contains(CONTAINER);
        boolean listener = (NET + "ClientMessageListener").equals(node.superName) || (NET + "ServerMessageListener").equals(node.superName);
        for (var method : node.methods) {
            if (container && method.name.equals("getItems") && method.desc.equals("()L" + MC + "core/NonNullList;")
                    && node.methods.stream().noneMatch(m -> m.name.equals("getContainerItems") && m.desc.equals(method.desc))) {
                var bridge = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "getContainerItems", method.desc, null, null);
                bridge.instructions.add(new VarInsnNode(ALOAD,0));
                bridge.instructions.add(new MethodInsnNode(INVOKEVIRTUAL,node.name,method.name,method.desc,false));
                bridge.instructions.add(new InsnNode(ARETURN));
                generated.add(bridge);
            }
            if (listener && method.name.equals("handle") && method.desc.startsWith("(Ljava/lang/Record;")
                    && (method.access & ACC_BRIDGE) != 0) {
                String changed = method.desc.replace("(Ljava/lang/Record;","(Ljava/lang/Object;");
                if (api.link(node.superName,"handle",changed) != null) method.desc = changed;
            }
            if (method.desc.equals("(L" + STAGE + ";)V") && (method.access & ACC_STATIC) == 0
                    && (method.name.equals("onCommonSetup") || method.name.equals("onClientSetup"))
                    && node.methods.stream().noneMatch(m -> m.name.equals(method.name) && m.desc.equals("()V"))) {
                var bridge = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC,method.name,"()V",null,null);
                var code = bridge.instructions;
                code.add(new VarInsnNode(ALOAD,0));
                code.add(new FieldInsnNode(GETSTATIC,STAGE,"ACTIVE","L" + STAGE + ";"));
                boolean itf = (node.access & ACC_INTERFACE) != 0;
                code.add(new MethodInsnNode(itf ? INVOKEINTERFACE : INVOKEVIRTUAL,node.name,method.name,method.desc,itf));
                code.add(new InsnNode(RETURN));
                generated.add(bridge);
            }
            for (var op : method.instructions.toArray()) {
                if (!(op instanceof MethodInsnNode call) || !call.owner.startsWith(API)) continue;
                String owner = call.owner, name = call.name;
                if (owner.equals(CORE + "ModConstructor") && name.equals("construct")) redirect(api,call,HOOKS);
                else if (owner.equals(API + "client/core/v1/ClientModConstructor") && name.equals("construct")) redirect(api,call,CLIENT);
                else if (owner.equals(CORE + "Proxy") && name.equals("getGameServer")) redirect(api,call,HOOKS);
                else if (owner.equals(CORE + "Proxy") && name.equals("getKeyMappingComponent")) redirect(api,call,CLIENT);
                else if (owner.equals(CORE + "CommonAbstractions") && name.equals("canEquip")) redirect(api,call,HOOKS);
                else if (owner.equals(API + "resources/v1/PackResourcesHelper") && name.equals("buildClientPack")) redirect(api,call,CLIENT);
                else if (owner.equals(NET + "NetworkHandler") && call.desc.contains("Ljava/lang/Record;")) {
                    // 新版发送方法的泛型擦除从 Record 改为具体方向的消息接口。
                    String type = NET + (name.equals("sendToServer") || name.equals("toServerboundPacket")
                            ? "ServerboundMessage" : "ClientboundMessage");
                    String desc = call.desc.replace("Ljava/lang/Record;", "L" + type + ";");
                    if (api.link(owner,name,desc) != null && (desc.contains("Message;)") || desc.endsWith("Message;Z)V"))) {
                        boolean trailingFlag = desc.endsWith("Message;Z)V");
                        if (trailingFlag) method.instructions.insertBefore(call,new InsnNode(SWAP));
                        method.instructions.insertBefore(call,new TypeInsnNode(CHECKCAST,type));
                        if (trailingFlag) method.instructions.insertBefore(call,new InsnNode(SWAP));
                        call.desc = desc;
                    } else redirect(api,call,NETWORK);
                }
                else if (owner.equals(CONFIG + "serialization/ConfigDataSet") && name.equals("toString")
                        && call.getOpcode() == INVOKESTATIC) redirect(api,call,CONFIG + "serialization/KeyedValueProvider");
            }
        }
    }

    private static void redirect(Api api, MethodInsnNode call, String target) {
        String desc = call.getOpcode() == INVOKESTATIC ? call.desc : "(L" + call.owner + ";" + call.desc.substring(1);
        var link = api.link(target,call.name,desc);
        if (link == null || (link.flags() & ACC_STATIC) == 0) return;
        call.owner = target;
        call.desc = desc;
        call.itf = (api.type(target).flags() & ACC_INTERFACE) != 0;
        call.setOpcode(INVOKESTATIC);
    }
}

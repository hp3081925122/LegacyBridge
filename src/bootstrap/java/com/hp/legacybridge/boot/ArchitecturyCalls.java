package com.hp.legacybridge.boot;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipFile;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;

import static com.hp.legacybridge.boot.Api.*;
import static org.objectweb.asm.Opcodes.*;

/** 旧调用方继续持有原生 API 对象。仅对签名已变化的入口生成转接。 */
final class ArchitecturyCalls {
    static final String ROOT = "dev/architectury/";
    static final String BRIDGE = LIB + "architectury/ArchitecturyBridge";
    private static final String FLUIDS = LIB + "architectury/ArchitecturyFluids";
    private static final String FLUID = ROOT + "fluid/FluidStack", HOOKS = ROOT + "hooks/fluid/FluidStackHooks";
    private static final String NET = ROOT + "networking/", MANAGER = NET + "NetworkManager";
    private static final String MESSAGE = NET + "simple/Message", DECODER = NET + "simple/MessageDecoder";
    private static final String TRANSFORMER = NET + "transformers/PacketTransformer";
    private static final String CLIENT = ROOT + "event/events/client/", COMMON = ROOT + "event/events/common/";
    private static final String BUF = "L" + MC + "network/FriendlyByteBuf;";
    private static final String REG = "L" + MC + "network/RegistryFriendlyByteBuf;";
    private static final String ACCESS = "L" + MC + "core/RegistryAccess;";
    private static final String TAG = "L" + MC + "nbt/CompoundTag;";
    private static final String BUFFERS = LIB + "net/Buffers";
    private static final Map<String,String> CALLBACKS = Map.of(
            MANAGER + "$NetworkReceiver", "Receiver", DECODER, "Decoder",
            COMMON + "LootEvent$ModifyLootTable", "Loot", COMMON + "PlayerEvent$PlayerRespawn", "Respawn",
            CLIENT + "ClientGuiEvent$RenderHud", "Hud", CLIENT + "ClientGuiEvent$ScreenRenderPre", "Before",
            CLIENT + "ClientGuiEvent$ScreenRenderPost", "After", CLIENT + "ClientTooltipEvent$Item", "Tooltip",
            CLIENT + "ClientRawInputEvent$MouseScrolled", "Scroll", CLIENT + "ClientScreenInputEvent$MouseScrolled", "ScreenScroll");
    private ArchitecturyCalls() {}

    static void verifyProvider(ZipFile old, Path path) throws IOException {
        if (old.getEntry(ROOT + "platform/forge/EventBuses.class") == null)
            throw new IOException("Unrecognized embedded Architectury API");
        try (var zip = new ZipFile(path.toFile())) {
            check(zip, ROOT + "platform/hooks/EventBusesHooks", "getModEventBus", "(Ljava/lang/String;)Ljava/util/Optional;");
            check(zip, MANAGER, "sendToServer", "(L" + MC + "resources/ResourceLocation;" + REG + ")V");
            check(zip, FLUID, "read", "(" + REG + ")L" + FLUID + ";");
        }
    }

    private static void check(ZipFile zip, String owner, String method, String desc) throws IOException {
        var entry = zip.getEntry(owner + ".class");
        if (entry != null) {
            var reader = new ClassReader(Archive.bytes(zip, entry));
            int flags = Api.describe(reader, false).entries().getOrDefault(method + desc, 0);
            if (reader.getClassName().equals(owner) && (flags & (ACC_PUBLIC | ACC_STATIC)) == (ACC_PUBLIC | ACC_STATIC)) return;
        }
        throw new IOException("Incompatible native Architectury API: " + owner + "." + method);
    }

    static String map(String name) {
        return name.equals(ROOT + "platform/forge/EventBuses") ? BRIDGE : name;
    }

    static void patch(Api api, ClassNode node, List<MethodNode> generated) {
        for (int i = 0; i < node.interfaces.size(); ++i) {
            String parent = node.interfaces.get(i);
            if (!CALLBACKS.containsKey(parent)) continue;
            String adapter = BRIDGE + "$" + CALLBACKS.get(parent);
            node.interfaces.set(i, adapter);
            if (node.signature != null) node.signature = node.signature.replace("L" + parent + ";", "L" + adapter + ";")
                    .replace("L" + parent + "<", "L" + adapter + "<");
        }
        for (var body : node.methods) {
            forward(api, node, body, generated);
            for (var insn : body.instructions.toArray()) {
                if (insn instanceof InvokeDynamicInsnNode indy && indy.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")) {
                    var target = Type.getReturnType(indy.desc);
                    if (target.getSort() != Type.OBJECT) continue;
                    String adapter = CALLBACKS.get(target.getInternalName());
                    if (adapter != null) indy.desc = indy.desc.substring(0, indy.desc.indexOf(')') + 1) + "L" + BRIDGE + "$" + adapter + ";";
                } else if (insn instanceof MethodInsnNode call) {
                    adapt(api, body, call);
                }
            }
        }
    }

    private static void adapt(Api api, MethodNode body, MethodInsnNode call) {
        String owner = call.owner;
        if (call.name.equals("arch$tab") && owner.equals(MC + "world/item/Item$Properties")) {
            redirect(call, BRIDGE);
            return;
        }
        if (owner.equals(FLUID) || owner.equals(HOOKS)) {
            if (call.desc.contains(TAG) || Set.of("hasTag", "removeChildTag", "isTagEqual").contains(call.name)) {
                redirect(call, FLUIDS);
                return;
            }
        }
        if (owner.equals(COMMON + "LootEvent$LootTableModificationContext") && call.name.equals("addPool")
                && call.desc.equals("(L" + MC + "world/level/storage/loot/LootPool;)V")) {
            redirect(call, BRIDGE);
            return;
        }
        if (owner.equals(MANAGER + "$NetworkReceiver") && call.name.equals("receive")) {
            call.desc = call.desc.replace(BUF, "Ljava/lang/Object;");
            return;
        }
        if (call.name.equals("toPacket") && (owner.equals(NET + "NetworkChannel") || owner.equals(MESSAGE)
                || api.inherits(owner, MESSAGE)) && !call.desc.contains(ACCESS)) {
            body.instructions.insertBefore(call, new MethodInsnNode(INVOKESTATIC, BUFFERS, "access", "()" + ACCESS, false));
            call.desc = call.desc.replace(")", ACCESS + ")");
            return;
        }
        if (!call.desc.contains(BUF)) return;
        if (owner.equals(MANAGER) || owner.equals(FLUID) || owner.equals(HOOKS) || owner.equals(DECODER)
                || owner.equals(TRANSFORMER + "$TransformationSink") || owner.equals(TRANSFORMER)
                || owner.equals(MESSAGE) && call.name.equals("write")) {
            // 转换器的缓冲区后还跟着上下文和接收端，先暂存后续参数再恢复原顺序。
            var params = Type.getArgumentTypes(call.desc);
            int buffer = 0;
            while (buffer < params.length && !params[buffer].getDescriptor().equals(BUF)) ++buffer;
            if (buffer == params.length) return;
            var list = new InsnList();
            int[] slots = new int[params.length];
            for (int i = params.length - 1; i > buffer; --i) {
                slots[i] = body.maxLocals;
                body.maxLocals += params[i].getSize();
                list.add(new VarInsnNode(params[i].getOpcode(ISTORE), slots[i]));
            }
            list.add(new MethodInsnNode(INVOKESTATIC, BUFFERS, "wrap", "(Lio/netty/buffer/ByteBuf;)" + REG, false));
            for (int i = buffer + 1; i < params.length; ++i)
                list.add(new VarInsnNode(params[i].getOpcode(ILOAD), slots[i]));
            body.instructions.insertBefore(call, list);
            call.desc = call.desc.replace(BUF, REG);
        }
    }

    private static void redirect(MethodInsnNode call, String target) {
        if (call.getOpcode() != INVOKESTATIC) call.desc = "(L" + call.owner + ";" + call.desc.substring(1);
        call.setOpcode(INVOKESTATIC);
        call.owner = target;
        call.itf = false;
    }

    private static void forward(Api api, ClassNode node, MethodNode method, List<MethodNode> generated) {
        if (!method.desc.contains(BUF) || (method.access & (ACC_STATIC | ACC_PRIVATE)) != 0) return;
        boolean packet = method.name.equals("write") && method.desc.equals("(" + BUF + ")V") && api.inherits(node.name, MESSAGE);
        boolean transform = (method.name.equals("inbound") || method.name.equals("outbound")) && api.inherits(node.name, TRANSFORMER);
        boolean sink = method.name.equals("accept") && api.inherits(node.name, TRANSFORMER + "$TransformationSink");
        if (!packet && !transform && !sink) return;
        String desc = method.desc.replace(BUF, REG);
        if (node.methods.stream().anyMatch(m -> m.name.equals(method.name) && m.desc.equals(desc))) return;
        boolean itf = (node.access & ACC_INTERFACE) != 0;
        var bridge = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE, method.name, desc, null, null);
        bridge.visitVarInsn(ALOAD, 0);
        int slot = 1;
        for (var arg : Type.getArgumentTypes(desc)) {
            bridge.visitVarInsn(arg.getOpcode(ILOAD), slot);
            slot += arg.getSize();
        }
        bridge.visitMethodInsn(itf ? INVOKEINTERFACE : INVOKEVIRTUAL, node.name, method.name, method.desc, itf);
        bridge.visitInsn(Type.getReturnType(desc).getOpcode(IRETURN));
        generated.add(bridge);
    }
}

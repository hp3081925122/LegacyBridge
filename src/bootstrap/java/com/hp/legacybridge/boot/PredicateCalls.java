package com.hp.legacybridge.boot;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;
import static com.hp.legacybridge.boot.Api.*;
import static org.objectweb.asm.Opcodes.*;

/** 只接管旧版已消失的签名，保留新版自身的条件和范围实现。 */
final class PredicateCalls {
    private static final String ROOT = MC + "advancements/critereon/";
    private static final String TARGET = LIB + "LegacyPredicates";
    private static final String JSON = "Lcom/google/gson/JsonElement;";
    private static final String BOUNDS = ROOT + "MinMaxBounds";

    static void patch(AbstractInsnNode op) {
        if (op instanceof FieldInsnNode f && f.getOpcode() == GETSTATIC && f.name.equals("ANY")
                && f.owner.startsWith(ROOT) && f.desc.equals("L" + f.owner + ";")) {
            switch (f.owner) {
                case ROOT + "ContextAwarePredicate" -> f.owner = LIB + "LegacyCriteria";
                case ROOT + "NbtPredicate" -> { f.owner = TARGET; f.name = "ANY_NBT"; }
                case ROOT + "ItemPredicate" -> { f.owner = TARGET; f.name = "ANY_ITEM"; }
                case ROOT + "LocationPredicate" -> { f.owner = TARGET; f.name = "ANY_LOCATION"; }
                case ROOT + "EntityPredicate" -> { f.owner = TARGET; f.name = "ANY_ENTITY"; }
            }
        }
        if (!(op instanceof MethodInsnNode c) || !c.owner.startsWith(ROOT)) return;
        if (c.owner.equals(BOUNDS) && c.getOpcode() == INVOKEVIRTUAL && c.name.equals("isAny") && c.desc.equals("()Z")) {
            c.setOpcode(INVOKEINTERFACE);
            c.itf = true;
            return;
        }
        String reader = switch (c.owner) {
            case ROOT + "NbtPredicate" -> "nbt";
            case ROOT + "ItemPredicate" -> "item";
            case ROOT + "LocationPredicate" -> "location";
            case ROOT + "EntityPredicate" -> "entity";
            case BOUNDS + "$Ints" -> "ints";
            case BOUNDS + "$Doubles" -> "doubles";
            default -> null;
        };
        if (reader == null && !(c.owner.equals(BOUNDS) && c.getOpcode() == INVOKEVIRTUAL
                && (c.name.equals("getMin") || c.name.equals("getMax")))) return;
        if (c.getOpcode() == INVOKESTATIC) {
            if (c.name.equals("fromJson") && c.desc.equals("(" + JSON + ")L" + c.owner + ";")) c.name = reader;
            else if (!c.owner.equals(ROOT + "LocationPredicate") || !switch (c.name) {
                case "inBiome", "inStructure", "inDimension" ->
                        c.desc.equals("(L" + MC + "resources/ResourceKey;)L" + c.owner + ";");
                case "atYLocation" -> c.desc.equals("(L" + BOUNDS + "$Doubles;)L" + c.owner + ";");
                default -> false;
            }) return;
        } else if (c.getOpcode() == INVOKEVIRTUAL) {
            if (c.name.equals("serializeToJson") && c.desc.equals("()" + JSON))
                c.desc = Calls.withReceiver(c.owner, c.desc);
            else if (c.owner.startsWith(BOUNDS) && (c.name.equals("getMin") || c.name.equals("getMax"))
                    && c.desc.equals("()Ljava/lang/Number;"))
                c.desc = Calls.withReceiver(BOUNDS, c.desc);
            else if (c.owner.equals(ROOT + "NbtPredicate") && c.name.equals("matches")
                    && (c.desc.equals("(L" + MC + "nbt/Tag;)Z") || c.desc.equals("(L" + MC + "world/item/ItemStack;)Z")
                    || c.desc.equals("(L" + MC + "world/entity/Entity;)Z")))
                c.desc = Calls.withReceiver(c.owner, c.desc);
            else if (c.owner.equals(ROOT + "EntityPredicate") && c.name.equals("matches") &&
                    (c.desc.equals("(L" + MC + "server/level/ServerLevel;L" + MC + "world/phys/Vec3;L" + MC + "world/entity/Entity;)Z")
                    || c.desc.equals("(L" + MC + "server/level/ServerPlayer;L" + MC + "world/entity/Entity;)Z")))
                c.desc = Calls.withReceiver(c.owner, c.desc);
            else return;
            c.setOpcode(INVOKESTATIC);
            c.itf = false;
        } else return;
        c.owner = TARGET;
    }

    static Handle handle(Handle ref) {
        if (!ref.getOwner().startsWith(ROOT) || (ref.getTag() != H_INVOKESTATIC && ref.getTag() != H_INVOKEVIRTUAL)) return ref;
        var call = new MethodInsnNode(ref.getTag() == H_INVOKESTATIC ? INVOKESTATIC : INVOKEVIRTUAL,
                ref.getOwner(), ref.getName(), ref.getDesc(), ref.isInterface());
        patch(call);
        if (call.getOpcode() == INVOKEINTERFACE) return new Handle(H_INVOKEINTERFACE, call.owner, call.name, call.desc, true);
        return call.owner.equals(TARGET) ? new Handle(H_INVOKESTATIC, TARGET, call.name, call.desc, false) : ref;
    }
}

package com.hp.legacybridge.boot;

import java.util.*;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Calls.*;

/** 只在确有 JEI 引用的旧类内运行，不直接解析 JEI 或客户端类。 */
final class JeiCalls extends org.objectweb.asm.commons.Remapper {
    private static final String PREFIX = "mezz/jei/api/";
    private static final String HELPER = LIB + "jei/JeiBridge";
    private static final String PROPERTIES = PREFIX + "gui/handlers/IGuiProperties";
    private static final String BUILDER = PREFIX + "gui/builder/";
    private static final String PATCH = "L" + MC + "core/component/DataComponentPatch;";
    private static final String NBT = "L" + MC + "nbt/CompoundTag;";
    private static final String FLUID = "L" + MC + "world/level/material/Fluid;";
    private static final String FLUID_NBT = "(" + FLUID + "J" + NBT + ")";
    private static final Set<String> GETTERS = Set.of("getScreenClass","getGuiLeft","getGuiTop","getGuiXSize",
            "getGuiYSize","getScreenWidth","getScreenHeight");
    private final Names base;
    boolean used;
    JeiCalls(Names base) { this.base = base; }

    @Override public String map(String name) {
        if (!name.startsWith("mezz/jei/")) return base.map(name);
        used = true;
        return switch (name) {
            case "mezz/jei/common/gui/elements/DrawableNineSliceTexture" -> "mezz/jei/common/gui/elements/ScalableDrawable";
            case "mezz/jei/library/ingredients/TypedIngredient" -> "mezz/jei/common/ingredients/TypedIngredient";
            case "mezz/jei/gui/overlay/IngredientGridWithNavigation" -> "mezz/jei/gui/overlay/ingredients/IngredientGridWithNavigation";
            case PREFIX + "forge/ForgeTypes" -> PREFIX + "neoforge/NeoForgeTypes";
            case PREFIX + "recipe/category/extensions/vanilla/crafting/ICraftingCategoryExtension" -> LIB + "jei/OldCrafting";
            default -> name;
        };
    }
    @Override public String mapMethodName(String owner,String name,String desc) { return base.mapMethodName(owner,name,desc); }
    @Override public String mapFieldName(String owner,String name,String desc) { return base.mapFieldName(owner,name,desc); }
    @Override public String mapInvokeDynamicMethodName(String name,String desc) { return base.mapInvokeDynamicMethodName(name,desc); }

    private static boolean scroll(Api api, String owner, String name) {
        return name.equals("handleMouseScrolled") && api.inherits(owner, PREFIX + "gui/inputs/IJeiInputHandler")
                || name.equals("mouseScrolled") && api.inherits(owner, PREFIX + "gui/inputs/IJeiGuiEventListener");
    }
    private static boolean property(String name, String desc) {
        return GETTERS.contains(name) && desc.equals(name.equals("getScreenClass") ? "()Ljava/lang/Class;" : "()I");
    }
    private static String getter(String name) { return Character.toLowerCase(name.charAt(3)) + name.substring(4); }

    private static void call(Api api, MethodInsnNode m, InsnList code) {
        if (m.owner.equals(MC + "world/item/crafting/RecipeManager") || (m.name.equals("getId")
                && m.desc.equals("()L" + MC + "resources/ResourceLocation;") && api.inherits(m.owner, MC + "world/item/crafting/Recipe")
                && api.link(m.owner,m.name,m.desc) == null)) {
            String receiver = m.name.equals("getId") ? MC + "world/item/crafting/Recipe" : m.owner;
            String signature = withReceiver(receiver,m.desc);
            if (api.link(LIB + "jei/RecipeViews",m.name,signature) != null)
                redirect(m,LIB + "jei/RecipeViews",m.name,signature);
            return;
        }
        if (!m.owner.startsWith(PREFIX)) return;
        if (m.owner.equals(PROPERTIES) && property(m.name, m.desc)) {
            m.name = getter(m.name);
            return;
        }
        if (m.getOpcode() != INVOKESTATIC && m.getOpcode() != INVOKESPECIAL) {
            String signature = withReceiver(m.owner,m.desc);
            if (api.link(HELPER,m.name,signature) != null) {
                redirect(m, HELPER, m.name, signature);
                return;
            }
        }
        if (code == null) return;
        if (m.name.equals("addFluidStack") && m.owner.startsWith(BUILDER) && m.desc.startsWith(FLUID_NBT)) {
            code.insertBefore(m, direct(HELPER,"fluidPatch","(" + NBT + ")" + PATCH));
            m.desc = m.desc.replace(NBT,PATCH);
        }
        if (m.desc.equals("(DDD)Z") && scroll(api,m.owner,m.name)) {
            code.insertBefore(m,new InsnNode(DCONST_0));
            code.insertBefore(m,new InsnNode(DUP2_X2));
            code.insertBefore(m,new InsnNode(POP2));
            m.desc = "(DDDD)Z";
        }
    }
    private static Handle rewrite(Api api, Handle h) {
        if (h.getTag() != H_INVOKEINTERFACE && h.getTag() != H_INVOKEVIRTUAL) return h;
        var m = new MethodInsnNode(h.isInterface() ? INVOKEINTERFACE : INVOKEVIRTUAL,h.getOwner(),h.getName(),h.getDesc(),h.isInterface());
        call(api,m,null);
        return new Handle(m.getOpcode()==INVOKESTATIC ? H_INVOKESTATIC : h.getTag(),m.owner,m.name,m.desc,m.itf);
    }
    static void patch(Api api, ClassNode node, List<MethodNode> generated) {
        boolean props = api.inherits(node.name,PROPERTIES);
        boolean itf = (node.access & ACC_INTERFACE) != 0;
        for (var m : node.methods) {
            for (var insn : m.instructions.toArray()) {
                if (insn instanceof MethodInsnNode invoke) call(api,invoke,m.instructions);
                else if (insn instanceof InvokeDynamicInsnNode indy) {
                    for (int i=0;i<indy.bsmArgs.length;i++)
                        if (indy.bsmArgs[i] instanceof Handle h) indy.bsmArgs[i] = rewrite(api,h);
                } else if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Handle h) ldc.cst = rewrite(api,h);
            }
            if ((m.access & (ACC_STATIC | ACC_PRIVATE)) != 0) continue;
            if (m.name.equals("transferRecipe") && m.desc.startsWith("(L" + MC + "world/inventory/AbstractContainerMenu;Ljava/lang/Object;")
                    && (m.access & ACC_ABSTRACT) == 0 && api.inherits(node.name,PREFIX + "recipe/transfer/IRecipeTransferHandler")) {
                // 在编译器生成的泛型桥方法进行类型强转之前恢复旧对象。
                var pre = new InsnList();
                pre.add(new VarInsnNode(ALOAD,2));
                pre.add(direct(LIB + "jei/RecipeViews","unwrap","(Ljava/lang/Object;)Ljava/lang/Object;"));
                pre.add(new VarInsnNode(ASTORE,2));
                m.instructions.insert(pre);
            }
            boolean wheel = m.desc.equals("(DDD)Z") && scroll(api,node.name,m.name);
            if (!wheel && !(props && property(m.name,m.desc))) continue;
            String name = wheel ? m.name : getter(m.name);
            String desc = wheel ? "(DDDD)Z" : m.desc;
            if (node.methods.stream().anyMatch(other -> other.name.equals(name) && other.desc.equals(desc))) continue;
            var adapter = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC | ACC_BRIDGE,name,desc,null,null);
            var list = adapter.instructions;
            list.add(new VarInsnNode(ALOAD,0));
            if (wheel) for (int slot : new int[]{1,3,7}) list.add(new VarInsnNode(DLOAD,slot));
            list.add(new MethodInsnNode(itf ? INVOKEINTERFACE : INVOKEVIRTUAL,node.name,m.name,m.desc,itf));
            list.add(new InsnNode(m.desc.endsWith(";") ? ARETURN : IRETURN));
            generated.add(adapter);
        }
    }
}

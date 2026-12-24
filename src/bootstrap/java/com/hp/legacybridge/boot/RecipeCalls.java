package com.hp.legacybridge.boot;

import java.util.Map;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;
import static com.hp.legacybridge.boot.Api.*;
import static com.hp.legacybridge.boot.Names.*;

/** 保留原生配方作为外部类型，只在老配方实现端恢复旧构造器和输入签名。 */
final class RecipeCalls {
    static final String P = MC + "world/item/crafting/";
    static final String R = P + "Recipe";
    static final String MANAGER = R + "Manager";
    static final String TARGET = LIB + "recipe/LegacyRecipes";
    private static final Map<String,String> BASES = Map.of(P + "CustomRecipe",TARGET + "$Special",
            P + "SimpleCraftingRecipeSerializer",TARGET + "$Simple");
    private static final Map<String,String> CONTRACTS = Map.of(R,TARGET + "$Old",
            P + "CraftingRecipe",TARGET + "$Craft",R + "Serializer",LIB + "recipe/LegacySerializer");

    static void adapt(ClassNode node,Names names) {
        var parent = node.superName == null ? null : BASES.get(node.superName);
        if (parent != null) {
            names.features.add("Recipes");
            if (node.signature!=null) node.signature=node.signature.replace("L"+node.superName,"L"+parent);
            node.superName=parent;
        }
        for (int i=0;i<node.interfaces.size();i++) {
            String before=node.interfaces.get(i);
            String after=CONTRACTS.get(before);
            if (after==null) continue;
            names.features.add("Recipes");
            node.interfaces.set(i,after);
            if (node.signature!=null) node.signature=node.signature.replaceFirst(
                    java.util.regex.Pattern.quote("L"+before)+"(?:<[^<>]*>)?;",
                    java.util.regex.Matcher.quoteReplacement("L"+after+";"));
        }
        for (var method:node.methods) for (var op:method.instructions)
            if (op instanceof TypeInsnNode t && t.getOpcode()==NEW && BASES.containsKey(t.desc)) {
                t.desc=BASES.get(t.desc);
                names.features.add("Recipes");
            }
    }
    static void constructor(MethodInsnNode m) {
        if (m.name.equals("<init>")) m.owner=BASES.getOrDefault(m.owner,m.owner);
    }
}
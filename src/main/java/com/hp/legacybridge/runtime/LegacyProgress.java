package com.hp.legacybridge.runtime;

import java.util.*;
import java.util.stream.StreamSupport;
import net.minecraft.advancements.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerAdvancementManager;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** 旧进度自带编号。以现代持有者传递，在确实需要父子关系时查询当前客户端或服务器的进度树。 */
public final class LegacyProgress {
    private LegacyProgress() {}
    public static boolean award(net.minecraft.server.PlayerAdvancements states,AdvancementHolder a,String name) {
        // 旧版在普通进度管理器入口也排除模拟玩家。仅在被翻译的调用处恢复此判断。
        if (((com.hp.legacybridge.mixin.AdvancementAccessMixin)states).legacybridge$player()
                instanceof net.neoforged.neoforge.common.util.FakePlayer) return false;
        return states.award(a,name);
    }
    public static AdvancementHolder getAdvancement(ServerAdvancementManager manager,ResourceLocation id) { return manager.get(id); }
    public static ResourceLocation getId(AdvancementHolder a) { return a.id(); }
    public static DisplayInfo getDisplay(AdvancementHolder a) { return a.value().display().orElse(null); }
    public static Component getChatComponent(AdvancementHolder a) { return Advancement.name(a); }
    public static AdvancementRewards getRewards(AdvancementHolder a) { return a.value().rewards(); }
    public static Map<String,Criterion<?>> getCriteria(AdvancementHolder a) { return a.value().criteria(); }
    public static int getMaxCriteraRequired(AdvancementHolder a) { return a.value().requirements().size(); }
    public static String[][] getRequirements(AdvancementHolder a) {
        return a.value().requirements().requirements().stream().map(r -> r.toArray(String[]::new)).toArray(String[][]::new);
    }
    public static ResourceLocation[] getRecipes(AdvancementRewards rewards) { return rewards.recipes().toArray(ResourceLocation[]::new); }
    public static AdvancementType getFrame(DisplayInfo display) { return display.getType(); }
    public static ResourceLocation getBackground(DisplayInfo display) { return display.getBackground().orElse(null); }
    public static int getTexture(AdvancementType type) {
        return switch (type) { case TASK -> 0; case CHALLENGE -> 26; case GOAL -> 52; };
    }
    public static String getName(AdvancementType type) { return type.getSerializedName(); }
    public static AdvancementType byName(String name) {
        for (var type:AdvancementType.values()) if (type.getSerializedName().equals(name)) return type;
        throw new IllegalArgumentException("Unknown advancement frame: " + name);
    }
    private static final class Client {
        static AdvancementNode get(AdvancementHolder a) {
            var mc=net.minecraft.client.Minecraft.getInstance();
            var connection=mc==null?null:mc.getConnection();
            return connection==null?null:connection.getAdvancements().getTree().get(a);
        }
    }
    private static AdvancementNode node(AdvancementHolder a) {
        var server=ServerLifecycleHooks.getCurrentServer();
        if (server!=null && server.isSameThread()) return server.getAdvancements().tree().get(a);
        if (FMLEnvironment.dist.isClient()) {
            var n=Client.get(a);
            if (n!=null && n.holder()==a) return n;
        }
        return server==null?null:server.getAdvancements().tree().get(a);
    }
    public static AdvancementHolder getParent(AdvancementHolder a) {
        var node=node(a);
        return node==null || node.parent()==null ? null:node.parent().holder();
    }
    public static AdvancementHolder getRoot(AdvancementHolder a) {
        var node=node(a);
        return node==null ? a : node.root().holder();
    }
    public static Iterable<AdvancementHolder> getChildren(AdvancementHolder a) {
        var node=node(a);
        return node==null ? List.of() : values(node.children());
    }
    private static List<AdvancementHolder> values(Iterable<AdvancementNode> nodes) {
        return StreamSupport.stream(nodes.spliterator(),false).map(AdvancementNode::holder).toList();
    }
    public static AdvancementHolder get(AdvancementTree tree,ResourceLocation id) {
        var node=tree.get(id);
        return node==null ? null : node.holder();
    }
    public static Iterable<AdvancementHolder> getRoots(AdvancementTree tree) { return values(tree.roots()); }
    public static Collection<AdvancementHolder> getAllAdvancements(AdvancementTree tree) { return values(tree.nodes()); }
}
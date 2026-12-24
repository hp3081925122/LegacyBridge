package com.hp.legacybridge.runtime;

import com.hp.legacybridge.mixin.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;
import net.minecraft.core.component.*;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.trading.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;

public final class LegacyContent {
    private LegacyContent() {}

    public static StructurePlaceSettings setKeepLiquids(StructurePlaceSettings settings,boolean keep) {
        return settings.setLiquidSettings(keep ? LiquidSettings.APPLY_WATERLOGGING : LiquidSettings.IGNORE_WATERLOGGING);
    }
    public static boolean shouldKeepLiquids(StructurePlaceSettings settings) { return settings.shouldApplyWaterlogging(); }
    public static void setSecondsOnFire(Entity entity,int seconds) { entity.igniteForSeconds(seconds); }
    public static OptionalInt getFramedMapId(ItemFrame frame) {
        var id=frame.getFramedMapId(frame.getItem());
        return id==null ? OptionalInt.empty() : OptionalInt.of(id.id());
    }
    public static class Bowl extends Item {
        public Bowl(Item.Properties properties) { super(properties); }
        @Override public ItemStack finishUsingItem(ItemStack stack,Level level,LivingEntity user) {
            var taken=super.finishUsingItem(stack,level,user);
            if (user instanceof Player player && player.getAbilities().instabuild) return taken;
            return new ItemStack(Items.BOWL);
        }
    }

    /** 保留旧楼梯延迟取得基础方块的特性，全部方块注册后再绑定原生模型和抗爆来源。 */
    private static final Queue<Stair> STAIRS=new ConcurrentLinkedQueue<>();
    public static class Stair extends StairBlock {
        private final Supplier<BlockState> source;
        public Stair(BlockState state,BlockBehaviour.Properties properties) {
            super(state,properties);
            source=null;
        }
        public Stair(Supplier<BlockState> source,BlockBehaviour.Properties properties) {
            super(Blocks.AIR.defaultBlockState(),properties);
            this.source=Objects.requireNonNull(source);
            STAIRS.add(this);
        }
    }
    public static void finishStairs() {
        for (Stair s;(s=STAIRS.poll())!=null;) {
            var block=Objects.requireNonNull(s.source.get(),"Stair block supplier returned null");
            var access=(StairAccessMixin)s;
            access.legacybridge$base(block.getBlock());
            access.legacybridge$state(block);
        }
    }

    private static <T> void require(DataComponentPredicate.Builder builder,DataComponentType<T> type,ItemStack stack) {
        T value=stack.get(type);
        if (value!=null) builder.expect(type,value);
    }
    private static ItemCost cost(ItemStack stack) {
        var predicate=DataComponentPredicate.builder();
        for (var entry:stack.getComponentsPatch().entrySet())
            if (entry.getValue().isPresent()) require(predicate,entry.getKey(),stack);
        return new ItemCost(stack.getItemHolder(),stack.getCount(),predicate.build());
    }
    private static Optional<ItemCost> second(ItemStack stack) {
        return stack.isEmpty() ? Optional.empty() : Optional.of(cost(stack));
    }
    public static class Offer extends MerchantOffer {
        public Offer(ItemStack first,ItemStack sale,int limit,int xp,float rate) {
            super(cost(first),sale,limit,xp,rate);
        }
        public Offer(ItemStack first,ItemStack extra,ItemStack sale,int limit,int xp,float rate) {
            super(cost(first),second(extra),sale,limit,xp,rate);
        }
        public Offer(ItemStack first,ItemStack extra,ItemStack sale,int used,int limit,int xp,float rate) {
            super(cost(first),second(extra),sale,used,limit,xp,rate);
        }
        public Offer(ItemStack first,ItemStack extra,ItemStack sale,int used,int limit,int xp,float rate,int demand) {
            super(cost(first),second(extra),sale,used,limit,xp,rate,demand);
        }
        public Offer(CompoundTag data) {
            this(LegacyItems.of(data.getCompound("buy")),LegacyItems.of(data.getCompound("buyB")),
                    LegacyItems.of(data.getCompound("sell")),data.getInt("uses"),
                    data.contains("maxUses",Tag.TAG_ANY_NUMERIC) ? data.getInt("maxUses") : 4,
                    data.contains("xp",Tag.TAG_ANY_NUMERIC) ? data.getInt("xp") : 1,data.getFloat("priceMultiplier"),data.getInt("demand"));
            setSpecialPriceDiff(data.getInt("specialPrice"));
            if (data.contains("rewardExp") && !data.getBoolean("rewardExp")) ((OfferAccessMixin)this).legacybridge$rewards(false);
        }
    }
    public static CompoundTag createTag(MerchantOffer offer) {
        var data=new CompoundTag();
        data.put("buy",LegacyItems.serializeNBT(offer.getBaseCostA()));
        data.put("buyB",LegacyItems.serializeNBT(offer.getCostB()));
        data.put("sell",LegacyItems.serializeNBT(offer.getResult()));
        data.putInt("uses",offer.getUses());
        data.putInt("maxUses",offer.getMaxUses());
        data.putBoolean("rewardExp",offer.shouldRewardExp());
        data.putInt("xp",offer.getXp());
        data.putFloat("priceMultiplier",offer.getPriceMultiplier());
        data.putInt("specialPrice",offer.getSpecialPriceDiff());
        data.putInt("demand",offer.getDemand());
        return data;
    }
}
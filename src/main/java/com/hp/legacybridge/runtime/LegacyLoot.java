package com.hp.legacybridge.runtime;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.*;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** 按旧版语义在每次掉落时生成未指定的属性标识，连续的掉落函数保留上一次写入的属性。 */
public final class LegacyLoot extends LootItemConditionalFunction {
    private static final DeferredRegister<LootItemFunctionType<?>> TYPES = DeferredRegister.create(Registries.LOOT_FUNCTION_TYPE,"legacybridge");
    private static final Supplier<LootItemFunctionType<LegacyLoot>> TYPE = TYPES.register("set_attributes",() ->
            new LootItemFunctionType<>(codec()));
    public static void register(IEventBus bus) { TYPES.register(bus); }
    private record Rule(Optional<UUID> id, String name, Holder<Attribute> attribute, AttributeModifier.Operation operation,
                        NumberProvider amount, List<EquipmentSlotGroup> slots) {
        static final Codec<Rule> CODEC = RecordCodecBuilder.create(b -> b.group(
                net.minecraft.core.UUIDUtil.STRING_CODEC.optionalFieldOf("id").forGetter(Rule::id),
                Codec.STRING.optionalFieldOf("name","").forGetter(Rule::name),
                Attribute.CODEC.fieldOf("attribute").forGetter(Rule::attribute),
                AttributeModifier.Operation.CODEC.fieldOf("operation").forGetter(Rule::operation),
                NumberProviders.CODEC.fieldOf("amount").forGetter(Rule::amount),
                ExtraCodecs.nonEmptyList(EquipmentSlotGroup.CODEC.listOf()).fieldOf("slot").forGetter(Rule::slots)
        ).apply(b,Rule::new));
    }
    private static MapCodec<LegacyLoot> codec() {
        return RecordCodecBuilder.mapCodec(b -> commonFields(b)
                .and(Rule.CODEC.listOf().fieldOf("modifiers").forGetter((LegacyLoot entry) -> entry.rules))
                .apply(b,LegacyLoot::new));
    }
    private final List<Rule> rules;
    private LegacyLoot(List<LootItemCondition> conditions, List<Rule> rules) {
        super(conditions);
        this.rules = List.copyOf(rules);
    }
    @Override public LootItemFunctionType<LegacyLoot> getType() { return TYPE.get(); }
    @Override public Set<LootContextParam<?>> getReferencedContextParams() {
        Set<LootContextParam<?>> parameters = new HashSet<>();
        for (var rule : rules) parameters.addAll(rule.amount.getReferencedContextParams());
        return Set.copyOf(parameters);
    }
    @Override protected ItemStack run(ItemStack stack, LootContext context) {
        if (rules.isEmpty()) return stack;
        var key = DataComponents.ATTRIBUTE_MODIFIERS;
        var current = stack.getComponentsPatch().get(key);
        ItemAttributeModifiers result = current == null || current.isEmpty() ? ItemAttributeModifiers.EMPTY : current.get();
        for (Rule rule : rules) {
            var uuid = rule.id.orElseGet(UUID::randomUUID);
            var slot = rule.slots.get(context.getRandom().nextInt(rule.slots.size()));
            var modifier = Modifiers.make(uuid,rule.name,rule.amount.getFloat(context),rule.operation);
            result = result.withModifierAdded(rule.attribute,modifier,slot);
        }
        stack.set(key,result);
        return stack;
    }
}
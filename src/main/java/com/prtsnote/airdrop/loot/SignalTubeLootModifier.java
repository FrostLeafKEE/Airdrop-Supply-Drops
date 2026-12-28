package com.prtsnote.airdrop.loot;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.prtsnote.airdrop.config.AirdropConfig;
import com.prtsnote.airdrop.registry.ModItems;
import com.prtsnote.airdrop.registry.ModLootModifiers;
import com.prtsnote.airdrop.server.AirdropEvents;
import com.prtsnote.airdrop.world.item.SignalTubeItem;
import net.fabricmc.fabric.api.loot.v2.LootTableEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.Serializer;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;

/** Appends a bonus signal tube roll to vanilla structure chests; never replaces existing supplies. */
public final class SignalTubeLootModifier {
    private SignalTubeLootModifier() {}

    public static void register() {
        LootTableEvents.MODIFY.register((resourceManager, lootManager, id, tableBuilder, source) -> {
            if (!id.getNamespace().equals("minecraft") || !id.getPath().startsWith("chests/")) return;
            tableBuilder.withPool(LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1))
                    .when(ChanceCondition::instance)
                    .add(LootItem.lootTableItem(ModItems.SIGNAL_TUBE).apply(BindFunction.builder())));
        });
    }

    public static final class ChanceCondition implements LootItemCondition {
        public static final ChanceCondition INSTANCE = new ChanceCondition();
        public static ChanceCondition instance() { return INSTANCE; }
        @Override public LootItemConditionType getType() { return ModLootModifiers.SIGNAL_TUBE_CHANCE; }
        @Override public boolean test(LootContext context) {
            return context.getRandom().nextDouble() < AirdropConfig.SIGNAL_LOOT_CHANCE.get();
        }
    }

    public static final class ChanceSerializer implements Serializer<ChanceCondition> {
        @Override public void serialize(JsonObject json, ChanceCondition value, JsonSerializationContext ctx) {}
        @Override public ChanceCondition deserialize(JsonObject json, JsonDeserializationContext ctx) {
            return ChanceCondition.INSTANCE;
        }
    }

    public static final class BindFunction implements LootItemFunction {
        public static final BindFunction INSTANCE = new BindFunction();
        public static LootItemFunction.Builder builder() { return () -> INSTANCE; }
        @Override public LootItemFunctionType getType() { return ModLootModifiers.BIND_SIGNAL_TUBE; }
        @Override public ItemStack apply(ItemStack stack, LootContext context) {
            if (context.getRandom().nextDouble() < AirdropConfig.SIGNAL_RANDOM_CHANCE.get()) {
                return SignalTubeItem.randomStack();
            }
            var type = AirdropEvents.chooseType(context.getLevel(), context.getRandom());
            return type == null ? SignalTubeItem.randomStack() : SignalTubeItem.boundStack(type);
        }
    }

    public static final class BindSerializer implements Serializer<BindFunction> {
        @Override public void serialize(JsonObject json, BindFunction value, JsonSerializationContext ctx) {}
        @Override public BindFunction deserialize(JsonObject json, JsonDeserializationContext ctx) {
            return BindFunction.INSTANCE;
        }
    }
}

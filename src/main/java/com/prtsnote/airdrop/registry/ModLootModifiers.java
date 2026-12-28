package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.loot.SignalTubeLootModifier;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemConditionType;

public final class ModLootModifiers {
    public static final LootItemConditionType SIGNAL_TUBE_CHANCE = Registry.register(
            BuiltInRegistries.LOOT_CONDITION_TYPE,
            new ResourceLocation(AirdropMod.MOD_ID, "signal_tube_chance"),
            new LootItemConditionType(new SignalTubeLootModifier.ChanceSerializer()));

    public static final LootItemFunctionType BIND_SIGNAL_TUBE = Registry.register(
            BuiltInRegistries.LOOT_FUNCTION_TYPE,
            new ResourceLocation(AirdropMod.MOD_ID, "bind_signal_tube"),
            new LootItemFunctionType(new SignalTubeLootModifier.BindSerializer()));

    public static void register() {}

    private ModLootModifiers() {}
}

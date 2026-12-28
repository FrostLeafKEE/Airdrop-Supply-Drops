package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.world.item.SignalTubeItem;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

public final class ModItems {
    public static final SignalTubeItem SIGNAL_TUBE = Registry.register(
            BuiltInRegistries.ITEM,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "signal_tube"),
            new SignalTubeItem(new Item.Properties().stacksTo(16)));

    public static void register() {}

    private ModItems() {}
}

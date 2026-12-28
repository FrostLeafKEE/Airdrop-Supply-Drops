package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.world.menu.AirdropCrateMenu;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class ModMenuTypes {
    public static final MenuType<AirdropCrateMenu> AIRDROP_CRATE = Registry.register(
            BuiltInRegistries.MENU,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "airdrop_crate"),
            new MenuType<>(AirdropCrateMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static void register() {}

    private ModMenuTypes() {}
}

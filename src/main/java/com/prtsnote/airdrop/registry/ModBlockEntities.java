package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.world.block.entity.AirdropCrateBlockEntity;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;

public final class ModBlockEntities {
    public static final BlockEntityType<AirdropCrateBlockEntity> AIRDROP_CRATE = Registry.register(
            BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "airdrop_crate"),
            BlockEntityType.Builder.of(AirdropCrateBlockEntity::new, ModBlocks.AIRDROP_CRATE).build(null));

    public static void register() {}

    private ModBlockEntities() {}
}

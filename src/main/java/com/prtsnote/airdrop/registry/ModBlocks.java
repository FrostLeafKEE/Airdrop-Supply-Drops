package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.world.block.AirdropCrateBlock;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

public final class ModBlocks {
    public static final Block AIRDROP_CRATE = Registry.register(
            BuiltInRegistries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "airdrop_crate"),
            new AirdropCrateBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.CHEST)
                    .strength(0.65F, 3600000.0F)
                    .pushReaction(PushReaction.BLOCK).noOcclusion()));

    public static void register() {}

    private ModBlocks() {}
}

package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.world.entity.AirdropPlane;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import com.prtsnote.airdrop.world.entity.SignalFlare;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<FallingAirdrop> FALLING_AIRDROP = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "falling_airdrop"),
            EntityType.Builder.<FallingAirdrop>of(FallingAirdrop::new, MobCategory.MISC)
                    .sized(0.98F, 0.98F).clientTrackingRange(32).updateInterval(3).fireImmune()
                    .build("airdrop_supply_drops:falling_airdrop"));

    public static final EntityType<SignalFlare> SIGNAL_FLARE = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "signal_flare"),
            EntityType.Builder.<SignalFlare>of(SignalFlare::new, MobCategory.MISC)
                    .sized(.2F, .2F).clientTrackingRange(16).updateInterval(1).fireImmune()
                    .build("airdrop_supply_drops:signal_flare"));

    public static final EntityType<AirdropPlane> PLANE = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            ResourceLocation.fromNamespaceAndPath(AirdropMod.MOD_ID, "airdrop_plane"),
            EntityType.Builder.<AirdropPlane>of(AirdropPlane::new, MobCategory.MISC)
                    .sized(1, 1).clientTrackingRange(32).updateInterval(3).fireImmune()
                    .build("airdrop_supply_drops:airdrop_plane"));

    public static void register() {}

    private ModEntities() {}
}

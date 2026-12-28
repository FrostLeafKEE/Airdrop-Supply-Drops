package com.prtsnote.airdrop.registry;

import com.prtsnote.airdrop.AirdropMod;
import com.prtsnote.airdrop.particle.SmokeParticleOptions;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public final class ModParticles {
    // Retain the resource ID so existing particle-description overrides still match.
    public static final ParticleType<SmokeParticleOptions> RED_SMOKE = Registry.register(
            BuiltInRegistries.PARTICLE_TYPE,
            new ResourceLocation(AirdropMod.MOD_ID, "red_smoke"),
            new ParticleType<SmokeParticleOptions>(true, SmokeParticleOptions.DESERIALIZER) {
                @Override
                public com.mojang.serialization.Codec<SmokeParticleOptions> codec() {
                    return SmokeParticleOptions.CODEC;
                }
            });

    public static void register() {}

    private ModParticles() {}
}

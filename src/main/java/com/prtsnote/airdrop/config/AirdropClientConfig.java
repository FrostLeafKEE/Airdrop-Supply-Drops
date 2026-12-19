package com.prtsnote.airdrop.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class AirdropClientConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();

    public enum SmokeQuality {
        OFF(0), LOW(1), MEDIUM(3), HIGH(6);

        private final int samples;
        SmokeQuality(int samples) { this.samples = samples; }
        public boolean accepts(int sample) { return sample < samples; }
    }

    public static final ForgeConfigSpec.EnumValue<SmokeQuality> SMOKE_QUALITY = BUILDER
            .comment("Density of supply smoke on this client. HIGH keeps every particle, MEDIUM half, LOW one in six.")
            .defineEnum("smoke_quality", SmokeQuality.HIGH);
    public static final ForgeConfigSpec.BooleanValue AIRCRAFT_LOD = BUILDER
            .comment("Simplify distant aircraft at 128 and 256 blocks.")
            .define("aircraft_lod", true);
    public static final ForgeConfigSpec SPEC = BUILDER.build();

    public static boolean emitSmoke() {
        var quality = SMOKE_QUALITY.get();
        if (quality == SmokeQuality.HIGH) return true;
        return quality != SmokeQuality.OFF && quality.accepts(java.util.concurrent.ThreadLocalRandom.current().nextInt(6));
    }

    private AirdropClientConfig() {}
}

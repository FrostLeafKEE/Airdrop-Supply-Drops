package com.prtsnote.airdrop.config;

import net.fabricmc.loader.api.FabricLoader;

public final class AirdropClientConfig {
    public static final TomlConfig SPEC = new TomlConfig();

    public enum SmokeQuality {
        OFF(0), LOW(1), MEDIUM(3), HIGH(6);

        private final int samples;
        SmokeQuality(int samples) { this.samples = samples; }
        public boolean accepts(int sample) { return sample < samples; }
    }

    public static final TomlConfig.EnumValue<SmokeQuality> SMOKE_QUALITY = SPEC.defineEnum("", "smoke_quality",
            "Density of supply smoke on this client. HIGH keeps every particle, MEDIUM half, LOW one in six.",
            SmokeQuality.HIGH, SmokeQuality.class);
    public static final TomlConfig.BooleanValue AIRCRAFT_LOD = SPEC.define("", "aircraft_lod",
            "Simplify distant aircraft at 128 and 256 blocks.", true);

    public static void load() {
        SPEC.load(FabricLoader.getInstance().getConfigDir().resolve("airdrop_supply_drops-client.toml"));
    }

    public static boolean emitSmoke() {
        var quality = SMOKE_QUALITY.get();
        if (quality == SmokeQuality.HIGH) return true;
        return quality != SmokeQuality.OFF && quality.accepts(java.util.concurrent.ThreadLocalRandom.current().nextInt(6));
    }

    private AirdropClientConfig() {}
}

package com.prtsnote.airdrop.server;

import com.prtsnote.airdrop.config.AirdropConfig;
import com.prtsnote.airdrop.particle.SmokeParticleOptions;
import net.minecraft.server.level.ServerLevel;

public final class AirdropSmoke {
    private AirdropSmoke() {}

    public static void emit(ServerLevel level, double x, double y, double z, boolean airborne) {
        emit(level, x, y, z, airborne, null);
    }

    public static void emit(ServerLevel level, double x, double y, double z, boolean airborne,
                            com.prtsnote.airdrop.data.AirdropRules.Settings settings) {
        if (airborne && !AirdropConfig.AIRBORNE_SMOKE_ENABLED.get()) return;
        SmokeParticleOptions smoke = null;
        for (var player : level.players()) {
            if (player.distanceToSqr(x, y, z) <= 256 * 256) {
                if (smoke == null) smoke = new SmokeParticleOptions(settings != null && settings.smokeColor() != null
                        ? settings.smokeColor() : AirdropConfig.smokeColor());
                level.sendParticles(player, smoke, true, x, y, z, 6, 0.06, airborne ? 0.3 : 0.04, 0.06, airborne ? 0.02 : 0);
            }
        }
    }
}

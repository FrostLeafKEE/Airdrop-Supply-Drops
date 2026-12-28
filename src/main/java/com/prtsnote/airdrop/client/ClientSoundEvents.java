package com.prtsnote.airdrop.client;

import com.prtsnote.airdrop.world.block.entity.AirdropCrateBlockEntity;
import com.prtsnote.airdrop.world.entity.AirdropPlane;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Map;

public final class ClientSoundEvents {
    private static final Map<BlockPos, SmokeHissSound> SMOKE_LOOPS = new HashMap<>();
    private ClientSoundEvents() {}

    public static void onEntityJoin(Entity entity, ClientLevel level) {
        if (entity instanceof AirdropPlane plane) {
            Minecraft.getInstance().getSoundManager().play(new AircraftEngineSound(plane));
        }
        if (entity instanceof FallingAirdrop drop) {
            Minecraft.getInstance().getSoundManager().play(new DescentWindSound(drop));
        }
    }

    public static void tickCrate(AirdropCrateBlockEntity crate) {
        var pos = crate.getBlockPos();
        var previous = SMOKE_LOOPS.get(pos);
        if (previous != null) {
            if (previous.belongsTo(crate) && !previous.isStopped() && previous.shouldContinue()) return;
            previous.cancel();
            SMOKE_LOOPS.remove(pos);
        }
        var client = Minecraft.getInstance();
        var camera = client.getCameraEntity();
        if (!crate.isClientSmoking() || camera == null || camera.distanceToSqr(
                pos.getX() + .5, pos.getY() + 1.1, pos.getZ() + .5) > 32 * 32) return;
        var sound = new SmokeHissSound(crate);
        SMOKE_LOOPS.put(pos.immutable(), sound);
        client.getSoundManager().play(sound);
    }

    public static void clientTick(Minecraft client) {
        // Unloaded chunks no longer tick their crates; retire their loops here too.
        SMOKE_LOOPS.values().removeIf(sound -> {
            if (!sound.isStopped() && sound.shouldContinue()) return false;
            sound.cancel();
            return true;
        });
    }

    public static void onSoundEngineReload() {
        Minecraft.getInstance().execute(() -> {
            SMOKE_LOOPS.values().forEach(SmokeHissSound::cancel);
            SMOKE_LOOPS.clear();
        });
    }
}

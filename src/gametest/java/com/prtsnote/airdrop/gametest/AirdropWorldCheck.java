package com.prtsnote.airdrop.gametest;

import com.mojang.logging.LogUtils;
import com.prtsnote.airdrop.client.AircraftEngineSound;
import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.registry.ModSounds;
import com.prtsnote.airdrop.server.AirdropEvents;
import com.prtsnote.airdrop.world.entity.AirdropPlane;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Runs only in a copied development world, never packaged into the release jar. */
@Mod.EventBusSubscriber(modid = "airdrop_supply_drops", value = Dist.CLIENT)
public final class AirdropWorldCheck {
    private static boolean opening, prepared;
    private static volatile boolean finished;
    private static int ticks, pictures, landingTicks;
    private static volatile String failure;
    private static volatile boolean landed;
    private static volatile java.util.UUID primaryPlane, primaryCargo;
    private static final BlockPos SECOND = new BlockPos(4, 180, -4);
    private static boolean twoPlanes, twoDrops;
    private static java.util.UUID eventId;
    private static AircraftEngineSound engine;
    private static int flareSounds, parachuteSounds, landingSounds;
    private static final BlockPos GROUND = new BlockPos(0, 180, 0);

    @SubscribeEvent public static void onSound(net.minecraftforge.client.event.sound.PlaySoundEvent event) {
        if (!Boolean.getBoolean("airdrop.worldCheck") || event.getSound() == null) return;
        if (event.getSound() instanceof AircraftEngineSound sound) engine = sound;
        var id = event.getSound().getLocation();
        if (id.equals(ModSounds.FLARE.getId())) flareSounds++;
        if (id.equals(ModSounds.PARACHUTE.getId())) parachuteSounds++;
        if (id.equals(ModSounds.LANDING.getId())) landingSounds++;
    }

    @SubscribeEvent public static void serverTick(TickEvent.ServerTickEvent tick) {
        if (!Boolean.getBoolean("airdrop.worldCheck") || finished || tick.phase != TickEvent.Phase.END) return;
        var server = tick.getServer();
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        try {
            var level = server.overworld();
            var manager = AirdropEvents.get(server);
            if (!prepared) {
                for (var previous : manager.all()) manager.cancel(server, previous.id);
                level.setDayTime(6000);
                level.setWeatherParameters(6000, 0, false, false);
                for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
                    level.setBlockAndUpdate(GROUND.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                }
                for (int y = 0; y <= 64; y++) level.setBlockAndUpdate(GROUND.above(y), Blocks.AIR.defaultBlockState());
                for (int y = 0; y <= 64; y++) level.setBlockAndUpdate(SECOND.above(y), Blocks.AIR.defaultBlockState());
                var player = server.getPlayerList().getPlayers().get(0);
                player.setGameMode(GameType.SPECTATOR);
                player.teleportTo(level, 15, 245, 15, 0, 0);
                eventId = manager.begin(level, GROUND, AirdropTypes.all().get(ResourceLocation.parse("airdrop_supply_drops:tools")));
                if (eventId == null) throw new IllegalStateException("Cannot start preview event");
                primaryPlane = manager.find(eventId).planeId;
                primaryCargo = manager.find(eventId).dropId();
                com.prtsnote.airdrop.server.FlightNotice.send(level, player, GROUND);
                var cap = com.prtsnote.airdrop.config.AirdropConfig.MAX_AIRCRAFT;
                int original = cap.get();
                try {
                    cap.set(2);
                    if (manager.begin(level, SECOND, AirdropTypes.all().get(ResourceLocation.parse("airdrop_supply_drops:food"))) == null) {
                        throw new IllegalStateException("Second aircraft failed to dispatch");
                    }
                } finally {
                    cap.set(original);
                }
                prepared = true;
            }
            var event = manager.find(eventId);
            // The server retires the event after both cargo and aircraft finish.
            if (event == null) {
                if (level.getBlockEntity(GROUND) == null || level.getBlockEntity(SECOND) == null) throw new IllegalStateException("Preview event vanished before delivery");
                landed = true;
                return;
            }
            long age = AirdropEvents.now(server) - event.started;
            if (age == AirdropEvents.RELEASE_TICK - 35) {
                var camera = AirdropPlane.visualPosition(event, AirdropEvents.RELEASE_TICK - 30).add(14, 6, 14);
                server.getPlayerList().getPlayers().get(0).teleportTo(level, camera.x, camera.y, camera.z, 0, 0);
            }
            if (age == AirdropEvents.RELEASE_TICK - 5) server.getPlayerList().getPlayers().get(0).teleportTo(level, 8, 244, 8, 0, 0);
            if (age == AirdropEvents.RELEASE_TICK + 210) server.getPlayerList().getPlayers().get(0).teleportTo(level, 9, 185, 5, 0, 0);
            if (age >= AirdropEvents.RELEASE_TICK + 560) {
                if (event.stage != AirdropEvents.Stage.LANDED || level.getBlockEntity(GROUND) == null) {
                    throw new IllegalStateException("Crate did not land");
                }
                landed = true;
            }
        } catch (Exception error) { failure = error.toString(); }
    }

    @SubscribeEvent public static void clientTick(TickEvent.ClientTickEvent tick) {
        if (!Boolean.getBoolean("airdrop.worldCheck") || finished || tick.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        client.options.pauseOnLostFocus = false;
        try {
            if (++ticks > 6000) throw new IllegalStateException("World check timed out: " + client.screen);
            if (failure != null) throw new IllegalStateException(failure);
            if (!opening && client.getOverlay() == null && client.screen instanceof TitleScreen) {
                if (client.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER) == 0
                        || client.options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.AMBIENT) == 0) {
                    throw new IllegalStateException("World sound check requires non-zero master and ambient volume");
                }
                for (var entry : ModSounds.SOUNDS.getEntries()) {
                    var sounds = client.getSoundManager().getSoundEvent(entry.getId());
                    if (sounds == null || sounds.getWeight() == 0) throw new IllegalStateException("Missing sound " + entry.getId());
                    var sound = sounds.getSound(net.minecraft.util.RandomSource.create(0));
                    if (client.getResourceManager().getResource(sound.getPath()).isEmpty()) throw new IllegalStateException("Missing audio file " + sound.getPath());
                }
                opening = true;
                client.createWorldOpenFlows().openWorld("airdrop-worldcheck", () -> client.setScreen(new TitleScreen()));
            }
            if (client.level == null || client.player == null) return;
            client.options.hideGui = true;
            Vec3 target = Vec3.atCenterOf(GROUND);
            AirdropPlane plane = null;
            FallingAirdrop drop = null;
            int planes = 0, drops = 0;
            for (var entity : client.level.entitiesForRendering()) {
                if (entity instanceof AirdropPlane found) {
                    planes++;
                    if (found.getUUID().equals(primaryPlane)) plane = found;
                }
                if (entity instanceof FallingAirdrop found) {
                    drops++;
                    if (found.getUUID().equals(primaryCargo)) drop = found;
                }
            }
            twoPlanes |= planes >= 2;
            twoDrops |= drops >= 2;
            if (drop != null) target = drop.position().add(0, 1.5, 0);
            else if (pictures < 2 && plane != null) target = plane.visualPosition();
            else if (pictures == 2 && client.level.getBlockEntity(GROUND) != null) {
                target = target.add(2, 1, -2);
                landingTicks++;
                if (landingTicks == 6) snapshot(client, "airdrop-folding");
                if (landingTicks == 16) snapshot(client, "airdrop-fading");
            }
            client.player.lookAt(EntityAnchorArgument.Anchor.EYES, target);
            if (pictures == 0 && plane != null && plane.flightAge() >= AirdropEvents.RELEASE_TICK - 30 && plane.flightAge() < AirdropEvents.RELEASE_TICK) {
                snapshot(client, "airdrop-flight"); pictures++;
            } else if (pictures == 1 && drop != null && drop.deploymentTicks() >= 30) {
                snapshot(client, "airdrop-descent"); pictures++;
            }
            if (landed && landingTicks >= 36) {
                if (pictures != 2) throw new IllegalStateException("Missing flight/descent screenshots");
                if (engine == null || !engine.isStopped()) throw new IllegalStateException("Aircraft engine did not start or stop");
                if (!twoPlanes || !twoDrops || client.level.getBlockEntity(SECOND) == null) {
                    throw new IllegalStateException("Two simultaneous flights were not observed: " + twoPlanes + "/" + twoDrops);
                }
                if (flareSounds != 6 || parachuteSounds != 2 || landingSounds != 2) {
                    throw new IllegalStateException("Unexpected sound counts: " + flareSounds + "/" + parachuteSounds + "/" + landingSounds);
                }
                snapshot(client, "airdrop-landed");
                LogUtils.getLogger().info("AIRDROP_WORLD_CHECK_PASSED: two aircraft, two drops, two landed crates, sounds resolve; flight, descent and landing rendered; engine stopped after departure");
                finished = true;
                client.stop();
            }
        } catch (Exception error) {
            LogUtils.getLogger().error("AIRDROP_WORLD_CHECK_FAILED", error);
            finished = true;
            client.stop();
        }
    }

    private static void snapshot(Minecraft client, String name) throws java.io.IOException {
        try (var screenshot = Screenshot.takeScreenshot(client.getMainRenderTarget())) {
            screenshot.writeToFile(client.gameDirectory.toPath().resolve(name + ".png"));
        }
    }
}

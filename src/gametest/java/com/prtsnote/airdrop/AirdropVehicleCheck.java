package com.prtsnote.airdrop;

import com.mojang.logging.LogUtils;
import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.server.AirdropEvents;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Opt-in actual SBW client/world/restart check. Excluded from release JARs. */
@Mod.EventBusSubscriber(modid = "airdrop_supply_drops", value = Dist.CLIENT)
public final class AirdropVehicleCheck {
    private static BlockPos GROUND = new BlockPos(0, 180, 0);
    private static final String MODE = System.getProperty("airdrop.vehicleCheck", "");
    private static final boolean PHOTOS = MODE.startsWith("photo_");
    private static final boolean ARMORED = MODE.equals("armored") || MODE.equals("photo_armored");
    private static boolean opening, prepared, finished, captured, saved, drivingFocusRequested;
    private static boolean photoAreaSelected, photoFullscreenConfigured;
    private static volatile boolean landedPhotoCaptured;
    private static int photoWarmup, landedPhotoTicks;
    private static java.util.UUID eventId, nativeId, carrierId;
    private static volatile String failure;
    private static volatile int phase;
    private static int clientAge, serverAge, mountedAge, parkedAge;
    private static Vec3 driveStart;
    private static int initialEnergy;
    private static net.minecraft.client.KeyMapping sbwForward, sbwDismount;

    @SubscribeEvent public static void server(TickEvent.ServerTickEvent event) {
        if (MODE.isEmpty() || finished || event.phase != TickEvent.Phase.END) return;
        var server = event.getServer();
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        try {
            var level = server.overworld();
            var player = server.getPlayerList().getPlayers().get(0);
            var manager = AirdropEvents.get(server);
            serverAge++;
            if (PHOTOS && !prepared && photoWarmup < 120) {
                if (!photoAreaSelected) {
                    var type = AirdropTypes.all().get(new ResourceLocation("sbw_airdrops", ARMORED ? "armored_car" : "pickup"));
                    require(type != null, "Showcase type must be loaded from the independent addon");
                    BlockPos found = null;
                    for (int attempt = 0; attempt < 16 && found == null; attempt++) {
                        int x = 520 + (attempt % 4) * 32, z = 520 + (attempt / 4) * 32;
                        level.getChunk(x >> 4, z >> 4);
                        var ground = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                        if (level.getBlockState(ground.below()).is(Blocks.GRASS_BLOCK)
                                && type.payload().canLand(level, Vec3.atBottomCenterOf(ground), null, 0)) found = ground;
                    }
                    if (found == null) {
                        // The source fixture may be a void world. Build a grass photo stage in this disposable copy only.
                        found = new BlockPos(0, 180, 0);
                        for (int x = -128; x <= 128; x++) for (int z = -128; z <= 128; z++)
                            level.setBlock(new BlockPos(x, 179, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                        LogUtils.getLogger().info("SBW_PHOTO_STAGE: grass showcase floor in isolated QA copy");
                    }
                    GROUND = found;
                    player.stopRiding(); player.setGameMode(GameType.SPECTATOR);
                    player.teleportTo(level, GROUND.getX() + 14.5, GROUND.getY() + 8, GROUND.getZ() + 17.5, 140, 0);
                    level.setDayTime(6000); level.setWeatherParameters(6000, 0, false, false);
                    com.prtsnote.airdrop.config.AirdropConfig.ENABLED.set(false);
                    photoAreaSelected = true;
                    LogUtils.getLogger().info("SBW_PHOTO_LANDING_ZONE: {}", GROUND);
                }
                photoWarmup++;
                return;
            }
            if (!prepared) {
                require(net.minecraftforge.fml.ModList.get().isLoaded("superbwarfare"), "Actual SBW must be installed");
                com.prtsnote.airdrop.config.AirdropConfig.ENABLED.set(false);
                level.setDayTime(6000); level.setWeatherParameters(6000, 0, false, false);
                player.stopRiding(); player.setHealth(player.getMaxHealth());
                if (MODE.equals("save") || ARMORED || PHOTOS) {
                    // Only this isolated QA world is opened by the probe; remove vehicles left by a previous probe run.
                    for (var old : level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(GROUND).inflate(50),
                            entity -> net.minecraft.world.entity.EntityType.getKey(entity.getType()).getNamespace().equals("superbwarfare"))) old.discard();
                }
                if (MODE.equals("drive")) {
                    var vehicle = level.getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(GROUND).inflate(50),
                            entity -> net.minecraft.world.entity.EntityType.getKey(entity.getType()).toString().equals("superbwarfare:sodayo_pick_up"))
                            .stream().findFirst().orElseThrow();
                    nativeId = vehicle.getUUID(); carrierId = java.util.UUID.randomUUID();
                } else if (ARMORED || PHOTOS) {
                    for (var previous : manager.all()) manager.cancel(server, previous.id);
                    if (!PHOTOS) {
                        for (int x = -60; x <= 60; x++) for (int z = -60; z <= 60; z++)
                            level.setBlockAndUpdate(new BlockPos(x, 179, z), Blocks.STONE.defaultBlockState());
                    }
                    var type = AirdropTypes.all().get(new ResourceLocation("sbw_airdrops", ARMORED ? "armored_car" : "pickup"));
                    var drop = com.prtsnote.airdrop.registry.ModEntities.FALLING_AIRDROP.get().create(level);
                    drop.setPos(Vec3.atBottomCenterOf(GROUND).add(0, PHOTOS ? 22 : 16, 0));
                    require(drop.prepare(type), "LAV payload must prepare");
                    carrierId = drop.getUUID(); nativeId = drop.nativeEntityData().getUUID("UUID");
                    require(level.addFreshEntity(drop), "LAV carrier must enter the world");
                } else
                if (MODE.equals("save")) {
                    for (var previous : manager.all()) manager.cancel(server, previous.id);
                    for (int x = -60; x <= 60; x++) for (int z = -60; z <= 60; z++) {
                        level.setBlockAndUpdate(new BlockPos(x, 179, z), Blocks.STONE.defaultBlockState());
                    }
                    var type = AirdropTypes.all().get(new ResourceLocation("sbw_airdrops:pickup"));
                    require(type != null, "The separate SBW addon must supply its types on first world startup");
                    eventId = manager.begin(level, GROUND, type);
                    require(eventId != null, "Vehicle aircraft event must begin");
                } else {
                    var flight = manager.all().stream().filter(entry -> entry.cargo.contains("entity_payload")).findFirst().orElseThrow();
                    eventId = flight.id;
                    require(flight.stage == AirdropEvents.Stage.FALLING, "Restart must resume a falling vehicle");
                    require(flight.cargo.getCompound("entity_payload").getCompound("entity_data").hasUUID("UUID"), "Native UUID must be saved");
                }
                if (eventId != null) {
                    var flight = manager.find(eventId);
                    carrierId = flight.dropId();
                    nativeId = flight.cargo.getCompound("entity_payload").getCompound("entity_data").getUUID("UUID");
                }
                player.setGameMode(GameType.SPECTATOR);
                prepared = true;
                LogUtils.getLogger().info("SBW_VEHICLE_PROBE_STARTED: mode={} event={} carrier={} native={}", MODE, eventId, carrierId, nativeId);
            }
            var carrier = level.getEntity(carrierId);
            var delivered = level.getEntity(nativeId);
            if (carrier instanceof FallingAirdrop drop) {
                require(delivered == null, "Native SBW physics must not run in flight");
                require(drop.entityPayload() != null && drop.entityPayload().width() == (ARMORED ? 5 : 4), "Vehicle footprint must survive synchronization/restart");
                if (phase == 0) phase = 1;
                // Track the descending canopy and payload from a clear three-quarter view.
                double cameraY = drop.getY() + (ARMORED ? (PHOTOS ? 7 : 6) : (PHOTOS ? 5.5 : 5));
                player.teleportTo(level, GROUND.getX() + (ARMORED ? (PHOTOS ? 14.5 : 12.5) : (PHOTOS ? 11.5 : 9.5)),
                        cameraY, GROUND.getZ() + (ARMORED ? (PHOTOS ? 17.5 : 16.5) : (PHOTOS ? 14.5 : 12.5)), 140, 0);
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                        drop.position().add(0, ARMORED ? (PHOTOS ? 8.3 : 7.5) : (PHOTOS ? 6.9 : 6.5), 0));
                if (MODE.equals("save") && drop.deploymentTicks() == 30 && drop.getY() < GROUND.getY() + 48 && captured) {
                    server.saveEverything(false, true, true);
                    saved = true;
                    phase = 2;
                }
            } else if (delivered != null) {
                require(!MODE.equals("save"), "Save stage must stop before landing");
                require(delivered.getType().toString().contains(ARMORED ? "lav_150" : "sodayo_pick_up"), "Delivered entity must be the selected native SBW vehicle");
                if (PHOTOS && !landedPhotoCaptured) {
                    require(captured, "Airborne fullscreen photo must be saved before landing");
                    landedPhotoTicks++;
                    player.teleportTo(level, delivered.getX() + (ARMORED ? 6.5 : 5.5), delivered.getY() + (ARMORED ? 3.4 : 2.8),
                            delivered.getZ() + (ARMORED ? 8.5 : 7.5), 140, 0);
                    player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                            delivered.position().add(0, ARMORED ? 1.6 : 1.2, 0));
                    return;
                }
                if (phase < 3) {
                    var energy = delivered.getCapability(ForgeCapabilities.ENERGY).resolve().orElseThrow();
                    require(energy.getEnergyStored() > 0, "Delivered pickup must have usable native energy");
                    initialEnergy = energy.getEnergyStored();
                    require(initialEnergy == energy.getMaxEnergyStored(), "fill_energy must fill the native vehicle battery");
                    require(delivered.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getFloat("Health") > 0, "Native health must survive partial NBT overrides");
                    player.setGameMode(GameType.SURVIVAL);
                    player.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
                    player.teleportTo(level, delivered.getX() + 2, delivered.getY() + 1, delivered.getZ(), 90, 0);
                    var interaction = delivered.interact(player, InteractionHand.MAIN_HAND);
                    require(interaction.consumesAction() && player.getVehicle() == delivered, "Normal SBW interaction must allow boarding after landing");
                    driveStart = delivered.position();
                    phase = 3;
                    LogUtils.getLogger().info("SBW_VEHICLE_LANDED: native={} full_energy={} normal_interaction=mounted", nativeId, initialEnergy);
                }
                mountedAge++;
                double travelled = delivered.position().subtract(driveStart).horizontalDistance();
                if (phase == 3 && mountedAge >= 20 && travelled > 5) {
                    phase = 5;
                    LogUtils.getLogger().info("SBW_VEHICLE_DRIVE_OBSERVED: native={} distance={} position={} passengers={}", nativeId, travelled, delivered.position(), delivered.getPassengers().size());
                }
                if (phase == 5) parkedAge++;
                if ((phase == 5 && parkedAge >= 100) || (phase == 3 && mountedAge >= 220)) {
                    double distance = delivered.position().subtract(driveStart).horizontalDistance();
                    int energy = delivered.getCapability(ForgeCapabilities.ENERGY).resolve().orElseThrow().getEnergyStored();
                    require(player.getVehicle() == delivered, "Driver must remain in the delivered vehicle: distance=" + distance + " vehicle=" + delivered.position() + " player=" + player.position());
                    require(distance > 1 && energy < initialEnergy, "SBW must drive using native controls/energy: distance=" + distance + " energy=" + energy);
                    require(level.getEntitiesOfClass(delivered.getClass(), delivered.getBoundingBox().inflate(50)).stream()
                            .filter(entity -> entity.getUUID().equals(nativeId)).count() == 1, "Restart must produce exactly one native vehicle");
                    require(level.getBlockEntity(GROUND) == null, "No supply crate may replace the vehicle");
                    phase = 4;
                    LogUtils.getLogger().info("SBW_VEHICLE_CHECK_PASSED: actual_sbw=0.8.9.2 mode={} saved_in_flight={} native_uuid={} distance={} energy={} no_duplicate=true", MODE, MODE.equals("resume"), nativeId, distance, energy);
                }
            }
            if (serverAge > 2400) throw new IllegalStateException("Vehicle server probe timed out; phase=" + phase);
        } catch (Exception error) { failure = error.toString(); LogUtils.getLogger().error("SBW_VEHICLE_SERVER_FAILED", error); }
    }

    @SubscribeEvent public static void client(TickEvent.ClientTickEvent event) {
        if (MODE.isEmpty() || finished || event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        client.options.pauseOnLostFocus = false;
        client.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
        try {
            if (PHOTOS && !photoFullscreenConfigured) {
                if (!client.getWindow().isFullscreen()) client.getWindow().toggleFullScreen();
                client.options.hideGui = true;
                client.options.fov().set(50);
                client.options.renderDistance().set(12);
                photoFullscreenConfigured = true;
            }
            if (++clientAge > 4000) throw new IllegalStateException("Vehicle client probe timed out");
            if (failure != null) throw new IllegalStateException(failure);
            if (client.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) client.setScreen(new TitleScreen());
            if (!opening && client.getOverlay() == null && client.screen instanceof TitleScreen) {
                opening = true;
                client.createWorldOpenFlows().loadLevel(new TitleScreen(), PHOTOS ? "airdrop-vehiclephotos" : "airdrop-vehiclecheck");
            }
            if (client.level == null || client.player == null) return;
            if (phase == 1 && carrierId != null && client.screen == null && client.getOverlay() == null && client.player.tickCount > 20) {
                net.minecraft.world.entity.Entity carrier = null;
                for (var candidate : client.level.entitiesForRendering()) if (candidate.getUUID().equals(carrierId)) { carrier = candidate; break; }
                if (carrier instanceof FallingAirdrop drop && drop.deploymentTicks() == 30) {
                    require(drop.entityPayload() != null && drop.payloadPreview() != null, "Client must construct the native SBW model preview");
                    require(client.getEntityRenderDispatcher().getRenderer(drop.payloadPreview()) != null, "Native SBW renderer must be available");
                    var appearances = com.prtsnote.airdrop.client.AirdropAppearanceResources.INSTANCE;
                    require(drop.appearance().toString().equals("sbw_airdrops:military"), "Vehicle must sync its military appearance");
                    require(appearances.canopy(drop.appearance()).toString().equals("sbw_airdrops:entity/military_parachute"),
                            "Military OBJ canopy must bake with valid textures, without falling back to the default");
                    require(appearances.rig(drop.appearance()).cords().size() == 12, "Military rig must have twelve suspension lines");
                    if (!captured && drop.getY() < GROUND.getY() + 50 && (!PHOTOS || drop.tickCount >= 55)) {
                        screenshot(client, PHOTOS ? (ARMORED ? "01-lav-airdrop-fullscreen.png" : "04-pickup-airdrop-fullscreen.png")
                                : MODE.equals("save") ? "sbw-airdrop-in-flight.png" : ARMORED ? "sbw-lav-airdrop.png" : "sbw-airdrop-resumed.png");
                        captured = true;
                    }
                }
            }
            if (PHOTOS && landedPhotoTicks >= 35 && !landedPhotoCaptured && client.screen == null && client.getOverlay() == null) {
                screenshot(client, ARMORED ? "02-lav-landed-fullscreen.png" : "05-pickup-landed-fullscreen.png");
                landedPhotoCaptured = true;
            }
            if (sbwForward == null) {
                var keys = Class.forName("com.atsuishio.superbwarfare.init.ModKeyMappings");
                sbwForward = (net.minecraft.client.KeyMapping) keys.getField("MOVE_FORWARD").get(null);
                sbwDismount = (net.minecraft.client.KeyMapping) keys.getField("DISMOUNT").get(null);
            }
            if (phase == 3 && !drivingFocusRequested) {
                // SBW intentionally ignores driving keys unless its real game window owns the mouse/focus.
                // Focus this isolated QA client once; never bypass the native input or networking checks.
                org.lwjgl.glfw.GLFW.glfwFocusWindow(client.getWindow().getWindow());
                client.mouseHandler.grabMouse();
                drivingFocusRequested = true;
                if (PHOTOS) { client.options.hideGui = false; client.options.fov().set(70); }
                LogUtils.getLogger().info("SBW_VEHICLE_INPUT_FOCUS_REQUESTED: window_active={} mouse_grabbed={}",
                        client.isWindowActive(), client.mouseHandler.isMouseGrabbed());
            }
            client.options.keyUp.setDown(false);
            sbwDismount.setDown(false);
            sbwForward.setDown(phase == 3);
            if (phase == 2 && saved) {
                LogUtils.getLogger().info("SBW_VEHICLE_SAVE_PASSED: native={} screenshot={} quitting_for_real_restart=true", nativeId, captured);
                finished = true; client.stop();
            } else if (phase == 4) {
                screenshot(client, PHOTOS ? (ARMORED ? "03-lav-driving-fullscreen.png" : "06-pickup-driving-fullscreen.png")
                        : ARMORED ? "sbw-lav-driving.png" : "sbw-airdrop-driving.png");
                client.options.keyUp.setDown(false);
                sbwForward.setDown(false);
                finished = true; client.stop();
            }
        } catch (Exception error) {
            LogUtils.getLogger().error("SBW_VEHICLE_CHECK_FAILED", error);
            client.options.keyUp.setDown(false);
            if (sbwForward != null) sbwForward.setDown(false);
            finished = true; client.stop();
        }
    }
    private static void screenshot(Minecraft client, String name) throws java.io.IOException {
        if (PHOTOS) {
            require(client.getWindow().isFullscreen(), "Photo must be captured in the real fullscreen game mode");
            require(client.getMainRenderTarget().width >= 1280 && client.getMainRenderTarget().height >= 720,
                    "Photo must use the native fullscreen framebuffer, not the small development window");
        }
        var file = client.gameDirectory.toPath().resolve("screenshots").resolve(name);
        java.nio.file.Files.createDirectories(file.getParent());
        try (var screenshot = Screenshot.takeScreenshot(client.getMainRenderTarget())) { screenshot.writeToFile(file); }
        if (PHOTOS) LogUtils.getLogger().info("SBW_FULLSCREEN_PHOTO_SAVED: {} {}x{} fullscreen={}", name,
                client.getMainRenderTarget().width, client.getMainRenderTarget().height, client.getWindow().isFullscreen());
    }
    private static void require(boolean ok, String message) { if (!ok) throw new IllegalStateException(message); }
}

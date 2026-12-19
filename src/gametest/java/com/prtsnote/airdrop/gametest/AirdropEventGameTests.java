package com.prtsnote.airdrop.gametest;

import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.server.AirdropEvents;
import com.prtsnote.airdrop.config.AirdropConfig;
import com.prtsnote.airdrop.config.AirdropConfig.Broadcast;
import com.prtsnote.airdrop.server.FlightNotice;
import com.prtsnote.airdrop.world.block.entity.AirdropCrateBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;

@GameTestHolder("airdrop_supply_drops")
public final class AirdropEventGameTests {
    @GameTest(template = "airdrop_supply_drops:empty", batch = "dispatch")
    public static void noticesRespectScopeAndCoordinates(GameTestHelper h) {
        for (var scope : Broadcast.values()) {
            h.assertTrue(FlightNotice.receives(scope, true, true) == (scope != Broadcast.OFF), "Target " + scope);
            h.assertTrue(FlightNotice.receives(scope, false, true) == (scope == Broadcast.DIMENSION || scope == Broadcast.SERVER), "Local " + scope);
            h.assertTrue(FlightNotice.receives(scope, false, false) == (scope == Broadcast.SERVER), "Remote " + scope);
        }
        String[] names = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        for (int i = 0; i < names.length; i++) {
            double angle = i * Math.PI / 4;
            h.assertTrue(FlightNotice.bearing((int)Math.round(Math.sin(angle)), (int)Math.round(-Math.cos(angle))).equals(names[i]), names[i]);
        }
        h.assertTrue(FlightNotice.bearing(0, 0).equals("here"), "Directly overhead");
        boolean dir = AirdropConfig.SHOW_DIRECTION.get(), coords = AirdropConfig.SHOW_COORDINATES.get();
        try {
            var ground = new BlockPos(928, 65, 0);
            AirdropConfig.SHOW_DIRECTION.set(true);
            AirdropConfig.SHOW_COORDINATES.set(false);
            var local = FlightNotice.message(null, BlockPos.ZERO, ground);
            h.assertTrue(!local.getString().contains("928") && local.getSiblings().size() == 2, "Direction without coordinates");
            var remote = FlightNotice.message("example:test", null, ground);
            h.assertTrue(remote.getString().contains("example:test") && remote.getSiblings().size() == 1, "Remote dimension without bearing");
            AirdropConfig.SHOW_DIRECTION.set(false);
            AirdropConfig.SHOW_COORDINATES.set(true);
            var exact = FlightNotice.message(null, BlockPos.ZERO, ground);
            h.assertTrue(exact.getSiblings().size() == 1 && exact.getString().contains(ground.toShortString()), "Coordinates without bearing");
        } finally {
            AirdropConfig.SHOW_DIRECTION.set(dir);
            AirdropConfig.SHOW_COORDINATES.set(coords);
        }
        h.succeed();
    }

    @GameTest(template = "airdrop_supply_drops:empty", batch = "dispatch")
    public static void independentTimersRoundTrip(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var allowed = AirdropConfig.ALLOWED_DIMENSIONS.get();
        boolean separate = AirdropConfig.PER_DIMENSION.get();
        var world = net.minecraft.world.level.Level.OVERWORLD.location();
        var nether = net.minecraft.world.level.Level.NETHER.location();
        try {
            AirdropConfig.ALLOWED_DIMENSIONS.set(java.util.List.of(world.toString(), nether.toString()));
            AirdropConfig.PER_DIMENSION.set(true);
            var manager = new AirdropEvents();
            long time = AirdropEvents.now(server);
            manager.schedule(server, time);
            var saved = manager.save(new CompoundTag(), server.registryAccess());
            h.assertTrue(manager.dimensionTimers().keySet().equals(java.util.Set.of(world, nether)), "Only allowed dimensions have timers");
            var timers = saved.getCompound("dimension_timers");
            timers.putLong(world.toString(), time + 1);
            timers.putLong(nether.toString(), time + 500);
            var restored = AirdropEvents.load(saved, server.registryAccess());
            restored.schedule(server, time + 1);
            h.assertTrue(restored.dimensionTimers().get(world) == time + 1201, "Empty world retries in a minute");
            h.assertTrue(restored.dimensionTimers().get(nether) == time + 500, "Other dimension is unaffected");
            var again = AirdropEvents.load(restored.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            h.assertTrue(again.dimensionTimers().equals(restored.dimensionTimers()), "Preserve deadlines");
            AirdropConfig.ALLOWED_DIMENSIONS.set(java.util.List.of(world.toString()));
            again.schedule(server, time + 21);
            h.assertTrue(again.dimensionTimers().size() == 1 && again.nextEventAt() == time + 1201, "Remove disabled dimension");
            AirdropConfig.PER_DIMENSION.set(false);
            again.schedule(server, time + 22);
            h.assertTrue(again.dimensionTimers().isEmpty() && again.nextEventAt() > time + 22, "Change mode without duplicate events");
        } finally {
            AirdropConfig.ALLOWED_DIMENSIONS.set(allowed);
            AirdropConfig.PER_DIMENSION.set(separate);
        }
        h.succeed();
    }

    @GameTest(template = "airdrop_supply_drops:empty", batch = "parallel_aircraft")
    public static void multipleAircraftHaveIndependentCargo(GameTestHelper h) {
        var level = h.getLevel();
        var server = level.getServer();
        var manager = AirdropEvents.get(server);
        for (var previous : manager.all()) manager.cancel(server, previous.id);
        var pos = h.absolutePos(new BlockPos(2,2,2));
        var type = AirdropTypes.all().get(ResourceLocation.parse("airdrop_supply_drops:tools"));
        int limit = AirdropConfig.MAX_AIRCRAFT.get();
        try {
            AirdropConfig.MAX_AIRCRAFT.set(2);
            var first = manager.begin(level, pos, type);
            h.assertTrue(first != null && !manager.atCapacity(server), "First slot occupied");
            h.assertTrue(manager.begin(level, pos, type) == null, "Cannot reserve a landing twice");
            var second = manager.begin(level, pos.east(3), type);
            h.assertTrue(second != null && manager.atCapacity(server), "Second slot occupied");
            h.assertTrue(manager.begin(level, pos.west(3), type) == null, "Reject third flight");
            var restored = AirdropEvents.load(manager.save(new CompoundTag(), server.registryAccess()), server.registryAccess());
            h.assertTrue(restored.flightCount(server) == 2
                    && !restored.find(first).planeId.equals(restored.find(second).planeId)
                    && !restored.find(first).dropId().equals(restored.find(second).dropId()), "Unique flight and cargo after save");
            AirdropConfig.MAX_AIRCRAFT.set(1);
            manager.cancel(server, first);
            h.assertTrue(manager.atCapacity(server) && manager.find(second) != null, "Remaining flight survives lower limit");
            manager.cancel(server, second);
            h.assertTrue(!manager.atCapacity(server), "Both slots freed");
        } finally {
            for (var active : manager.all()) manager.cancel(server, active.id);
            AirdropConfig.MAX_AIRCRAFT.set(limit);
        }
        h.succeed();
    }

    @GameTest(template = "airdrop_supply_drops:empty")
    public static void flightAnimationRemainsContinuous(GameTestHelper helper) {
        var clock = new com.prtsnote.airdrop.world.entity.FlightAnimationClock();
        clock.synchronize(137);
        helper.assertTrue(clock.sample(0) == 137 && clock.sample(1) == 137, "Joining mid-flight must start at the received age");
        double lastFrame = clock.sample(1);
        for (int tick = 1; tick <= 200; tick++) {
            // Normal three-tick samples, a delayed burst, then steady delivery again.
            if (tick % 3 == 0 && (tick < 60 || tick > 72)) {
                double before = clock.sample(0.6F);
                clock.synchronize(137 + tick);
                helper.assertTrue(clock.sample(0.6F) == before, "Receiving a packet must not jump the current frame");
            }
            double endOfPreviousTick = clock.sample(1);
            clock.tick();
            helper.assertTrue(Math.abs(clock.sample(0) - endOfPreviousTick) < 0.000001, "Tick rollover must remain continuous");
            double step = clock.sample(1) - clock.sample(0);
            helper.assertTrue(step >= 0.749999 && step <= 1.250001, "Correction must not teleport or reverse the plane");
            for (int frame = 0; frame <= 8; frame++) {
                double age = clock.sample(frame / 8F);
                helper.assertTrue(age >= lastFrame && age - lastFrame <= 0.157, "Frames must move smoothly forward between packets");
                lastFrame = age;
            }
        }
        helper.assertTrue(Math.abs(clock.sample(1) - 337) < 3, "Smoothed time must stay near the authoritative flight");
        helper.succeed();
    }

    @GameTest(template = "airdrop_supply_drops:empty", batch = "flight_height", timeoutTicks = AirdropEvents.RELEASE_TICK + 40)
    public static void configuredHeightControlsFlightAndRelease(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var ground = helper.absolutePos(new BlockPos(2, 2, 2)).atY(180);
        level.setBlockAndUpdate(ground.below(), Blocks.STONE.defaultBlockState());
        var manager = AirdropEvents.get(server);
        var type = AirdropTypes.all().get(ResourceLocation.parse("example_airdrops:medical"));
        var setting = AirdropConfig.AIRCRAFT_HEIGHT;
        int previous = setting.get();
        java.util.UUID id;
        try {
            setting.set(120);
            id = manager.begin(level, ground, type);
        } finally {
            setting.set(previous);
        }
        helper.assertTrue(id != null, "A delivery with a higher configured flight height must start");
        var event = manager.find(id);
        int releaseY = ground.getY() + 120;
        var saved = manager.save(new CompoundTag(), server.registryAccess());
        var restored = AirdropEvents.load(saved, server.registryAccess()).find(id);
        helper.assertTrue(restored.flightY == releaseY, "An event save must preserve the configured release height");

        helper.runAfterDelay(100, () -> {
            var plane = aircraft(manager, id);
            helper.assertTrue(plane != null && plane.getY() == releaseY && plane.visualPosition().y == releaseY,
                    "The tracked and rendered aircraft must share the configured height");
            var loadedPlane = com.prtsnote.airdrop.registry.ModEntities.PLANE.get().create(level);
            loadedPlane.load(plane.saveWithoutId(new CompoundTag()));
            helper.assertTrue(loadedPlane.visualPosition().y == releaseY, "Aircraft NBT must preserve the flight height");
        });
        helper.runAfterDelay(AirdropEvents.RELEASE_TICK + 5, () -> {
            var drop = level.getEntity(event.dropId());
            helper.assertTrue(drop != null && drop.getY() <= releaseY && drop.getY() > releaseY - 3,
                    "Cargo must leave the aircraft at the same height after the config changes");
            manager.cancel(server, id);

            try {
                setting.set(512);
                var capped = manager.begin(level, ground, type);
                helper.assertTrue(capped != null, "A high setting must still allow drops near the build ceiling");
                try {
                    helper.assertTrue(manager.find(capped).flightY == level.getMaxBuildHeight() - 5,
                            "The aircraft must leave room below the dimension's build ceiling");
                } finally {
                    manager.cancel(server, capped);
                }
            } finally {
                setting.set(previous);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "airdrop_supply_drops:empty", timeoutTicks = AirdropEvents.RELEASE_TICK + 610)
    public static void fullEventAndRecovery(GameTestHelper helper) {
        BlockPos relative = new BlockPos(2, 180 - helper.absolutePos(BlockPos.ZERO).getY(), 2);
        var level = helper.getLevel();
        var server = level.getServer();
        var absolute = helper.absolutePos(relative);
        level.setBlockAndUpdate(absolute.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(absolute, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(absolute.above(), Blocks.AIR.defaultBlockState());
        var manager = AirdropEvents.get(server);
        // A failed prior test run may have left an event in this dedicated test world.
        for (var previous : manager.all()) manager.cancel(server, previous.id);
        var type = AirdropTypes.all().get(ResourceLocation.parse("example_airdrops:medical"));
        var pos = helper.absolutePos(relative);
        // The default fixture is only five blocks tall; clear remnants of old test markers above it.
        for (int y = 0; y < 64; y++) level.setBlockAndUpdate(pos.above(y), Blocks.AIR.defaultBlockState());
        var id = manager.begin(level, pos, type);
        helper.assertTrue(id != null, "Event must start");
        helper.assertTrue(manager.begin(level, pos.east(), type) == null, "Active event limit must reject a second event");
        var initial = manager.find(id);
        var originalDropId = initial.dropId();
        var originalCargo = initial.cargo.copy();
        var releasePoint = new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 60, pos.getZ() + 0.5);
        helper.assertTrue(Math.abs(com.prtsnote.airdrop.world.entity.AirdropPlane.visualPosition(initial,0).distanceTo(releasePoint) - 600) < 0.000001,
                "Spawned aircraft must appear 600 blocks before the landing point");
        // New flight regions and entity storage become accessible asynchronously.
        helper.runAfterDelay(100, () -> {
            var moving = aircraft(AirdropEvents.get(server),id);
            helper.assertTrue(moving != null && moving.position().distanceTo(moving.visualPosition()) < 0.000001
                            && Math.abs(moving.position().distanceTo(releasePoint)-500) < 3,
                    "An aircraft must keep moving through remote flight chunks: "
                            + (moving == null ? "not accessible" : "age="+moving.flightAge()+" distance="+moving.position().distanceTo(releasePoint)));
        });
        helper.assertTrue(Math.abs(com.prtsnote.airdrop.world.entity.AirdropPlane.visualPosition(initial, AirdropEvents.DEPARTURE_TICK)
                .distanceTo(releasePoint) - 400) < 0.000001, "Departure must be 400 blocks beyond the landing point");
        helper.runAfterDelay(AirdropEvents.FLARE_FIRST_TICK - 1, () -> helper.assertTrue(AirdropEvents.get(server).find(id).flares == 0, "No flare before the approach sequence"));
        helper.runAfterDelay(AirdropEvents.FLARE_FIRST_TICK + 2, () -> helper.assertTrue(AirdropEvents.get(server).find(id).flares == 1, "First flare six seconds before release"));
        helper.runAfterDelay(AirdropEvents.FLARE_FIRST_TICK + AirdropEvents.FLARE_INTERVAL + 2, () -> helper.assertTrue(AirdropEvents.get(server).find(id).flares == 2, "Second flare four seconds before release"));
        helper.runAfterDelay(AirdropEvents.FLARE_FIRST_TICK + 50, () -> {
            var plane = aircraft(AirdropEvents.get(server),id);
            var old = AirdropEvents.get(server);
            CompoundTag saved = old.save(new CompoundTag(), server.registryAccess());
            var legacy = saved.copy();
            legacy.remove("flight_path_version");
            for (var value : legacy.getList("events", 10)) {
                var entry = (CompoundTag) value;
                entry.putLong("started", entry.getLong("started") + AirdropEvents.LEGACY_FLIGHT_AGE_OFFSET);
                entry.remove("flight_y");
            }
            var migrated = AirdropEvents.load(legacy, server.registryAccess());
            helper.assertTrue(migrated.find(id).flightY == pos.getY() + 60, "Legacy events must keep their original release height");
            helper.assertTrue(migrated.find(id).started == old.find(id).started && migrated.find(id).flares == 2,
                    "Legacy event ages must preserve the visible position and flare progress");
            var legacyPlane = plane.saveWithoutId(new CompoundTag());
            legacyPlane.remove("flight_path_version");
            legacyPlane.remove("flight_height");
            legacyPlane.putInt("flight_age", plane.flightAge() - AirdropEvents.LEGACY_FLIGHT_AGE_OFFSET);
            var migratedPlane = com.prtsnote.airdrop.registry.ModEntities.PLANE.get().create(level);
            migratedPlane.load(legacyPlane);
            helper.assertTrue(migratedPlane.flightAge() == plane.flightAge()
                    && migratedPlane.visualPosition().distanceTo(plane.visualPosition()) < 0.000001,
                    "Legacy aircraft NBT must resume at the same rendered position");
            old.stopSession(server);
            var restored = AirdropEvents.load(saved, server.registryAccess());
            server.overworld().getDataStorage().set("airdrop_supply_drops_events", restored);
            restored.startSession(server);
            helper.assertTrue(restored.find(id).settings.equals(type.settings().resolve()), "Restart must preserve captured type settings");
            helper.assertTrue(restored.find(id).flares == 2, "Reload must preserve flare progress");
            helper.assertTrue(restored.find(id).dropId().equals(originalDropId), "Reload must preserve cargo UUID");
        });
        helper.runAfterDelay(AirdropEvents.FLARE_FIRST_TICK + 2 * AirdropEvents.FLARE_INTERVAL + 2, () -> helper.assertTrue(AirdropEvents.get(server).find(id).flares == 3, "Third flare two seconds before release"));
        helper.runAfterDelay(AirdropEvents.RELEASE_TICK - 1, () -> helper.assertTrue(level.getEntity(originalDropId) == null, "No cargo before all flare rounds finish"));
        helper.runAfterDelay(AirdropEvents.RELEASE_TICK + 5, () -> {
            var event = AirdropEvents.get(server).find(id);
            helper.assertTrue(event.stage == AirdropEvents.Stage.FALLING, "Must transition to falling");
            helper.assertTrue(event.flares == 3 && level.getEntity(originalDropId) != null, "Exactly three rounds before release");
        });
        helper.runAfterDelay(AirdropEvents.RELEASE_TICK + 60, () -> {
            // Simulate an unloaded entity: recovery must reuse the same UUID and saved inventory.
            var drop = level.getEntity(originalDropId);
            helper.assertTrue(drop != null, "Drop must exist before recovery test");
            drop.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        });
        helper.runAfterDelay(AirdropEvents.RELEASE_TICK + 100, () -> {
            var event = AirdropEvents.get(server).find(id);
            helper.assertTrue(level.getEntity(originalDropId) != null, "Missing cargo must recover from saved snapshot; event="
                    + (event == null ? "missing" : event.stage + " at=" + event.ground + " expected=" + pos));
        });
        helper.runAfterDelay(AirdropEvents.DEPARTURE_TICK - 5, () -> {
            var departing = aircraft(AirdropEvents.get(server),id);
            helper.assertTrue(departing != null && Math.abs(departing.visualPosition().distanceTo(releasePoint) - 395) <= 2,
                    "Aircraft must continue nearly 400 blocks past the drop before disappearing");
            helper.assertTrue(AirdropEvents.get(server).begin(level,pos.east(2),type) == null,
                    "A second event must remain blocked until the aircraft departs");
        });
        helper.runAfterDelay(AirdropEvents.DEPARTURE_TICK + 5, () -> {
            helper.assertTrue(level.getEntity(initial.planeId) == null, "Plane must leave after its flight");
            var current = AirdropEvents.get(server);
            helper.assertTrue(current.find(id).stage == AirdropEvents.Stage.FALLING, "First cargo must still be falling for this gate probe");
            var second = current.begin(level,pos.east(2),type);
            helper.assertTrue(second != null, "Aircraft departure must allow a new event while older cargo still falls");
            current.cancel(server,second);
        });
        helper.runAfterDelay(AirdropEvents.RELEASE_TICK + 560, () -> {
            var event = AirdropEvents.get(server).find(id);
            helper.assertTrue(event == null, "A completed flight and landing must retire their event record");
            var crate = (AirdropCrateBlockEntity) level.getBlockEntity(pos);
            helper.assertTrue(crate != null && id.equals(crate.eventId()), "Landed crate must belong to the event");
            var contents = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
            net.minecraft.world.ContainerHelper.loadAllItems(originalCargo, contents, server.registryAccess());
            for (int i = 0; i < 27; i++) helper.assertTrue(ItemStack.matches(contents.get(i), crate.getItem(i)), "Recovery changed inventory at slot " + i);
            var second = AirdropEvents.get(server).begin(level,pos.east(),type);
            helper.assertTrue(second != null, "A landed crate must never occupy the flight slot");
            AirdropEvents.get(server).cancel(server,second);
            helper.assertTrue(level.getBlockEntity(pos) == crate, "Starting or cancelling another delivery must preserve the old crate");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class,new AABB(pos).inflate(1)).isEmpty(), "Retiring an event must not scatter crate contents");
            helper.succeed();
        });
    }

    @GameTest(template = "airdrop_supply_drops:empty")
    public static void weightedTypesAndSchedulePersistence(GameTestHelper helper) {
        var counts = new java.util.HashMap<ResourceLocation, Integer>();
        var random = net.minecraft.util.RandomSource.create(1729);
        for (int i = 0; i < 12000; i++) {
            var type = AirdropEvents.chooseType(helper.getLevel(), random);
            helper.assertTrue(type != null, "Type selection must succeed");
            counts.merge(type.id(), 1, Integer::sum);
        }
        var types = AirdropTypes.all().values().stream().filter(type -> com.prtsnote.airdrop.data.AirdropValidation.lootTable(
                helper.getLevel().getServer(), type.lootTable()) != net.minecraft.world.level.storage.loot.LootTable.EMPTY).toList();
        long totalWeight = types.stream().mapToLong(AirdropTypes.Type::weight).sum();
        for (var type : types) {
            double expected = 12000.0 * type.weight() / totalWeight;
            helper.assertTrue(Math.abs(counts.getOrDefault(type.id(), 0) - expected) < Math.max(100, expected * .18),
                    "Weighted selection must include supply types with their declared weight: " + type.id());
        }
        var scheduler = new AirdropEvents();
        long now = AirdropEvents.now(helper.getLevel().getServer());
        scheduler.schedule(helper.getLevel().getServer(), now);
        long next = scheduler.nextEventAt();
        helper.assertTrue(next >= now + 24000 && next <= now + 36000, "Default interval must be 20..30 minutes");
        var restored = AirdropEvents.load(scheduler.save(new CompoundTag(), helper.getLevel().registryAccess()), helper.getLevel().registryAccess());
        helper.assertTrue(restored.nextEventAt() == next, "Restart must preserve next scheduled event");
        helper.succeed();
    }

    private static com.prtsnote.airdrop.world.entity.AirdropPlane aircraft(AirdropEvents manager,java.util.UUID id) {
        // The uncapped GameTest server outruns asynchronous remote chunk visibility.
        // Inspect the actual live aircraft, including while that visibility is pending.
        try {
            var field = AirdropEvents.class.getDeclaredField("aircraft");
            field.setAccessible(true);
            var value = ((java.util.Map<?,?>) field.get(manager)).get(id);
            return value instanceof com.prtsnote.airdrop.world.entity.AirdropPlane plane ? plane : null;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    @GameTest(template = "airdrop_supply_drops:empty", batch = "lifecycle")
    public static void landingAndBreakingDoNotEndFlight(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        var manager = AirdropEvents.get(server);
        for (var previous : manager.all()) manager.cancel(server,previous.id);
        var pos = helper.absolutePos(new BlockPos(2,2,2));
        level.setBlockAndUpdate(pos.below(),Blocks.STONE.defaultBlockState());
        var type = AirdropTypes.all().get(ResourceLocation.parse("airdrop_supply_drops:mineral"));
        var id = manager.begin(level,pos,type);
        helper.assertTrue(id != null, "Flight probe must start");
        helper.assertTrue(com.prtsnote.airdrop.server.AirdropServer.placeCrate(level,pos,type), "Early landing probe must place");
        var crate = (AirdropCrateBlockEntity) level.getBlockEntity(pos);
        crate.bindEvent(id);
        manager.landed(server,id,pos);
        helper.assertTrue(manager.begin(level,pos.east(),type) == null, "Landing before departure must not free the flight slot");
        level.destroyBlock(pos,false);
        helper.assertTrue(manager.find(id) != null && manager.hasFlightInProgress(server), "Breaking the crate must preserve its aircraft event");
        var event = manager.find(id);
        event.started = AirdropEvents.now(server) - AirdropEvents.DEPARTURE_TICK + 1;
        event.deadline = AirdropEvents.now(server) - 1;
        var saved = manager.save(new CompoundTag(),server.registryAccess());
        saved.putLong("next_event_at",AirdropEvents.now(server)-1);
        saved.putInt("interval_min_seconds",com.prtsnote.airdrop.config.AirdropConfig.INTERVAL_MIN_SECONDS.get());
        saved.putInt("interval_max_seconds",com.prtsnote.airdrop.config.AirdropConfig.INTERVAL_MAX_SECONDS.get());
        var restored = AirdropEvents.load(saved,server.registryAccess());
        helper.assertTrue(restored.hasFlightInProgress(server), "Restart must preserve a landed aircraft's final flight tick");
        long overdue = restored.nextEventAt();
        restored.schedule(server,AirdropEvents.now(server));
        helper.assertTrue(restored.nextEventAt() == overdue, "A due automatic check must wait for departure without adding a retry interval");
        manager.tick(server);
        helper.assertTrue(manager.find(id) != null && manager.begin(level,pos.east(),type) == null,
                "Old landed deadlines must not release or cancel an aircraft before departure");
        event.started--;
        manager.tick(server);
        helper.assertTrue(manager.find(id) == null && !manager.hasFlightInProgress(server), "The final departure tick must retire a landed event");
        var second = manager.begin(level,pos.east(),type);
        helper.assertTrue(second != null, "Departure must permit another event");
        manager.cancel(server,second);
        helper.succeed();
    }

    @GameTest(template = "airdrop_supply_drops:empty", batch = "lifecycle")
    public static void changedServerIntervalReschedulesPendingCheck(GameTestHelper helper) {
        var configMin = com.prtsnote.airdrop.config.AirdropConfig.INTERVAL_MIN_SECONDS;
        var configMax = com.prtsnote.airdrop.config.AirdropConfig.INTERVAL_MAX_SECONDS;
        int previousMin = configMin.get(), previousMax = configMax.get();
        var server = helper.getLevel().getServer();
        var manager = new AirdropEvents();
        long time = AirdropEvents.now(server);
        manager.schedule(server,time);
        try {
            configMin.set(15); configMax.set(15);
            manager.schedule(server,time+1);
            helper.assertTrue(manager.nextEventAt() == time+1+300, "Fixed server intervals must reset an existing pending check");
            var restored = AirdropEvents.load(manager.save(new CompoundTag(),server.registryAccess()),server.registryAccess());
            restored.schedule(server,time+2);
            helper.assertTrue(restored.nextEventAt() == manager.nextEventAt(), "Unchanged interval settings must preserve the scheduled time across restart");
            configMax.set(30); configMin.set(30);
            restored.schedule(server,time+3);
            helper.assertTrue(restored.nextEventAt() == time+3+600, "Changing a running server's interval must take effect without waiting for the old timer");
        } finally {
            configMax.set(previousMax); configMin.set(previousMin);
        }
        helper.succeed();
    }
}

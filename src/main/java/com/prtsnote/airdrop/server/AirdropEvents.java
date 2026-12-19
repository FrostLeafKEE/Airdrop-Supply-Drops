package com.prtsnote.airdrop.server;

import com.mojang.logging.LogUtils;
import com.prtsnote.airdrop.config.AirdropConfig;
import com.prtsnote.airdrop.data.AirdropTypes;
import com.prtsnote.airdrop.registry.ModEntities;
import com.prtsnote.airdrop.world.block.entity.AirdropCrateBlockEntity;
import com.prtsnote.airdrop.world.entity.FallingAirdrop;
import com.prtsnote.airdrop.world.entity.AirdropPlane;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

import java.util.*;

/** Authoritative event state. Entity NBT is a snapshot, never a second source of loot. */
public final class AirdropEvents extends SavedData {
    // The visible aircraft travels one block per tick: 600 before and 400 after the drop.
    public static final int RELEASE_TICK = 600;
    public static final int DEPARTURE_TICK = 1000;
    public static final int FLARE_FIRST_TICK = RELEASE_TICK - 120;
    public static final int FLARE_INTERVAL = 40;
    public static final int FLIGHT_PATH_VERSION = 2;
    public static final int LEGACY_FLIGHT_AGE_OFFSET = RELEASE_TICK - 240;
    static final int CRATE_HEADROOM = 4;
    public enum Stage { FLYING, FALLING, LANDED }
    public static final class Event {
        public UUID id, planeId;
        public ResourceLocation dimension;
        public BlockPos ground;
        public int flightY;
        public long started, deadline;
        public int flares;
        public float heading;
        public Stage stage = Stage.FLYING;
        public CompoundTag cargo;
        public com.prtsnote.airdrop.data.AirdropRules.Settings settings;
        public UUID dropId() { return cargo.getUUID("UUID"); }
    }
    private static final TicketType<UUID> TICKET = TicketType.create("airdrop_event", UUID::compareTo);
    private static final TicketType<UUID> FLIGHT_TICKET = TicketType.create("airdrop_aircraft", UUID::compareTo);
    private final Map<UUID, Event> events = new LinkedHashMap<>();
    private final Set<UUID> tickets = new HashSet<>();
    private final Map<UUID, ChunkPos> flightTickets = new HashMap<>();
    private final Map<UUID, AirdropPlane> aircraft = new HashMap<>();
    private long nextEventAt;
    private boolean separateTimers;
    private long nextDimensionScan;
    private final Map<ResourceLocation, Long> dimensionTimers = new HashMap<>();
    public Map<ResourceLocation, Long> dimensionTimers() { return Map.copyOf(dimensionTimers); }
    private long recoveryReadyAt;
    private int scheduledMinSeconds = -1, scheduledMaxSeconds = -1;

    public static AirdropEvents get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(AirdropEvents::load, AirdropEvents::new, "airdrop_supply_drops_events");
    }
    public Collection<Event> all() { return List.copyOf(events.values()); }
    public Event find(UUID id) { return events.get(id); }
    public long nextEventAt() { return nextEventAt; }
    public static long now(MinecraftServer server) { return server.overworld().getGameTime(); }
    public boolean hasFlightInProgress(MinecraftServer server) {
        return flightCount(server) != 0;
    }
    public int flightCount(MinecraftServer server) {
        long time = now(server);
        int active = 0;
        for (Event event : events.values()) if (time - event.started < DEPARTURE_TICK) active++;
        return active;
    }
    public boolean atCapacity(MinecraftServer server) {
        return flightCount(server) >= AirdropConfig.MAX_AIRCRAFT.get();
    }

    // Pending cargo owns its horizontal footprint until touchdown, even after the plane departs.
    boolean reserved(ServerLevel level, BlockPos ground, com.prtsnote.airdrop.data.EntityAirdropPayload payload) {
        for (Event event : events.values()) {
            if (event.stage == Stage.LANDED || !event.dimension.equals(level.dimension().location())) continue;
            var previous = event.cargo.getCompound("entity_payload").getCompound("config");
            float width = (payload == null ? 1 : payload.width()) + Math.max(1, previous.getFloat("width"));
            float length = (payload == null ? 1 : payload.length()) + Math.max(1, previous.getFloat("length"));
            if (2 * Math.abs(ground.getX() - event.ground.getX()) < width
                    && 2 * Math.abs(ground.getZ() - event.ground.getZ()) < length) return true;
        }
        return false;
    }
    private static ServerLevel level(MinecraftServer server, Event event) {
        return server.getLevel(ResourceKey.create(Registries.DIMENSION, event.dimension));
    }

    public void startSession(MinecraftServer server) {
        recoveryReadyAt = now(server) + 100;
        for (Event event : all()) {
            if (event.stage != Stage.LANDED || now(server) - event.started < DEPARTURE_TICK) hold(server, event);
        }
        setDirty();
    }

    public void stopSession(MinecraftServer server) {
        for (Event event : all()) releaseTicket(server, event);
        aircraft.clear();
    }

    private void hold(MinecraftServer server, Event event) {
        ServerLevel level = level(server, event);
        if (level != null && tickets.add(event.id)) {
            level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(event.ground), 2, event.id);
        }
        if (level != null) {
            long age = now(server) - event.started;
            if (age < DEPARTURE_TICK) {
                var current = new ChunkPos(BlockPos.containing(AirdropPlane.visualPosition(event, age)));
                var previous = flightTickets.put(event.id, current);
                if (!current.equals(previous)) {
                    level.getChunkSource().addRegionTicket(FLIGHT_TICKET, current, 2, event.id, true);
                    if (previous != null) level.getChunkSource().removeRegionTicket(FLIGHT_TICKET, previous, 2, event.id, true);
                }
            } else releaseFlightTicket(level, event.id);
        }
    }
    private void releaseFlightTicket(ServerLevel level, UUID id) {
        var previous = flightTickets.remove(id);
        if (previous != null) level.getChunkSource().removeRegionTicket(FLIGHT_TICKET, previous, 2, id, true);
    }
    private void releaseTicket(MinecraftServer server, Event event) {
        ServerLevel level = level(server, event);
        if (tickets.remove(event.id) && level != null) {
            level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(event.ground), 2, event.id);
        }
        if (level != null) releaseFlightTicket(level, event.id);
    }

    static int flightHeight(ServerLevel level, BlockPos ground, com.prtsnote.airdrop.data.EntityAirdropPayload payload) {
        int headroom = payload == null ? CRATE_HEADROOM : Math.max(CRATE_HEADROOM, (int) Math.ceil(payload.height()));
        int availableHeight = level.getMaxBuildHeight() - ground.getY() - headroom - 1;
        return Math.min(AirdropConfig.AIRCRAFT_HEIGHT.get(), availableHeight);
    }

    // Keep the configured altitude. Compare alternate routes only when the original path clips terrain.
    private static float chooseHeading(ServerLevel level, BlockPos ground, int flightY) {
        float first = level.random.nextFloat() * 360, best = first;
        int bestScore = Integer.MAX_VALUE;
        for (int i = 0; i < 6; i++) {
            float heading = (first + i * 30) % 360;
            double dx = Math.sin(Math.toRadians(heading)), dz = Math.cos(Math.toRadians(heading));
            int score = 0;
            for (int offset = -RELEASE_TICK; offset <= DEPARTURE_TICK - RELEASE_TICK; offset += 8) {
                int x = ground.getX() + (int) Math.round(dx * offset);
                int z = ground.getZ() + (int) Math.round(dz * offset);
                // Do not generate or ticket chunks just to plan a flight.
                var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
                if (chunk == null) continue;
                int top = chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
                score += Math.max(0, top + 4 - flightY);
                if (score >= bestScore) break;
            }
            if (score == 0) return heading;
            if (score < bestScore) {
                bestScore = score;
                best = heading;
            }
        }
        return best;
    }

    public UUID begin(ServerLevel level, BlockPos ground, AirdropTypes.Type type) {
        if (atCapacity(level.getServer()) || reserved(level, ground, type.payload())) return null;
        int height = flightHeight(level, ground, type.payload());
        if (height < AirdropConfig.MIN_AIRCRAFT_HEIGHT) return null;
        if (type.isEntity() && !type.payload().canLand(level, Vec3.atBottomCenterOf(ground), null, height)) return null;
        FallingAirdrop drop = ModEntities.FALLING_AIRDROP.get().create(level);
        if (drop == null) return null;
        int flightY = ground.getY() + height;
        drop.setPos(ground.getX() + 0.5, flightY, ground.getZ() + 0.5);
        if (!drop.prepare(type)) return null;
        Event event = new Event();
        event.id = UUID.randomUUID();
        event.planeId = UUID.randomUUID();
        event.dimension = level.dimension().location();
        event.ground = ground.immutable();
        event.flightY = flightY;
        event.started = now(level.getServer());
        event.deadline = event.started + 12000;
        event.heading = chooseHeading(level, ground, flightY);
        event.settings = type.settings().resolve();
        drop.bindEvent(event.id);
        event.cargo = drop.saveWithoutId(new CompoundTag());
        events.put(event.id, event);
        hold(level.getServer(), event);
        setDirty();
        spawnPlane(level, event);
        return event.id;
    }

    private AirdropPlane aircraft(ServerLevel level, Event event) {
        var cached = aircraft.get(event.id);
        if (cached != null && !cached.isRemoved() && cached.level() == level && cached.getUUID().equals(event.planeId)) return cached;
        aircraft.remove(event.id);
        if (level.getEntity(event.planeId) instanceof AirdropPlane plane) {
            aircraft.put(event.id, plane);
            return plane;
        }
        return null;
    }
    private void spawnPlane(ServerLevel level, Event event) {
        if (aircraft(level, event) != null) return;
        AirdropPlane plane = ModEntities.PLANE.get().create(level);
        if (plane == null) return;
        plane.setUUID(event.planeId);
        // The client only needs a model ID. Never send cargo stacks or vehicle data.
        if (!event.cargo.contains("entity_payload")) plane.setCrateAppearance(event.cargo.getString("appearance"));
        plane.configure(event.id, event.ground, event.flightY, event.heading, (int) (now(level.getServer()) - event.started));
        // The initial point can be outside the selected player's loaded area. Only the
        // current aircraft region is kept active, never the complete 1000-block route.
        level.getChunk(plane.blockPosition().getX() >> 4, plane.blockPosition().getZ() >> 4);
        if (level.addFreshEntity(plane)) aircraft.put(event.id, plane);
    }

    public boolean ownsDrop(UUID id, UUID entity) {
        Event event = find(id);
        return event != null && event.stage == Stage.FALLING && event.dropId().equals(entity);
    }
    public void landed(MinecraftServer server, UUID id, BlockPos pos) {
        Event event = find(id);
        if (event == null) return;
        event.stage = Stage.LANDED;
        event.ground = pos.immutable();
        // The block owns its inventory permanently. Retain this event only until its aircraft leaves.
        if (now(server) - event.started >= DEPARTURE_TICK) releaseTicket(server, event);
        setDirty();
    }

    public void cancel(MinecraftServer server, UUID id) {
        Event event = events.remove(id);
        if (event == null) return;
        releaseTicket(server, event);
        ServerLevel level = level(server, event);
        if (level != null) {
            var plane = aircraft(level, event);
            if (plane != null) plane.discard();
            var drop = level.getEntity(event.dropId());
            if (drop != null) drop.discard();
            if (event.stage == Stage.LANDED && level.hasChunkAt(event.ground)
                    && level.getBlockEntity(event.ground) instanceof AirdropCrateBlockEntity crate
                    && id.equals(crate.eventId())) level.removeBlock(event.ground, false);
        }
        aircraft.remove(id);
        setDirty();
    }

    public void forget(MinecraftServer server, UUID id) {
        Event event = events.remove(id);
        if (event != null) { releaseTicket(server, event); aircraft.remove(id); setDirty(); }
    }

    public static void onTick(TickEvent.ServerTickEvent tick) {
        if (tick.phase == TickEvent.Phase.END) get(tick.getServer()).tick(tick.getServer());
    }

    public void tick(MinecraftServer server) {
        long time = now(server);
        for (Event event : all()) {
            ServerLevel level = level(server, event);
            long age = time - event.started;
            // A newly loaded flight region can be visible before its entity-ticking
            // future completes. The authoritative event clock still drives the aircraft.
            if (level != null) {
                var plane = aircraft(level, event);
                if (plane != null) {
                    if (age >= DEPARTURE_TICK) plane.discard();
                    else plane.advanceTo((int) age);
                }
            }
            if (event.stage == Stage.LANDED && age >= DEPARTURE_TICK) {
                forget(server, event.id);
                continue;
            }
            if (level == null || (event.stage != Stage.LANDED && time >= event.deadline)) {
                cancel(server, event.id);
                continue;
            }
            hold(server, event);
            if (age < DEPARTURE_TICK && time >= recoveryReadyAt && time % 20 == 0) spawnPlane(level, event);
            if (event.stage == Stage.LANDED) continue;
            if (event.stage == Stage.FLYING) {
                while (event.flares < 3 && age >= FLARE_FIRST_TICK + event.flares * FLARE_INTERVAL) {
                    event.flares++;
                    setDirty();
                }
                AirdropPlane.emitFlares(level, event, age);
                if (age >= RELEASE_TICK && event.flares == 3) {
                    // Commit the phase before spawning, so a reloaded plane cannot release twice.
                    event.stage = Stage.FALLING;
                    setDirty();
                    restoreDrop(level, event);
                }
            } else if (time % 20 == 0) {
                var drop = level.getEntity(event.dropId());
                if (drop instanceof FallingAirdrop) {
                    event.cargo = drop.saveWithoutId(new CompoundTag());
                    setDirty();
                } else if (time >= recoveryReadyAt) restoreDrop(level, event);
            }
        }
        schedule(server, time);
    }

    private void restoreDrop(ServerLevel level, Event event) {
        if (level.getEntity(event.dropId()) != null) return;
        var drop = ModEntities.FALLING_AIRDROP.get().create(level);
        if (drop == null) return;
        drop.load(event.cargo.copy());
        drop.bindEvent(event.id);
        if (!level.addFreshEntity(drop)) LogUtils.getLogger().warn("Could not restore airdrop entity {} for {}", event.dropId(), event.id);
    }

    public static AirdropTypes.Type chooseType(ServerLevel level) {
        return chooseType(level, AirdropTypes.all().values());
    }

    public static AirdropTypes.Type chooseType(ServerLevel level, net.minecraft.util.RandomSource random) {
        return chooseType(level, AirdropTypes.all().values(), random);
    }

    private static AirdropTypes.Type chooseType(ServerLevel level, Collection<AirdropTypes.Type> candidates) {
        return chooseType(level, candidates, level.random);
    }

    private static AirdropTypes.Type chooseType(ServerLevel level, Collection<AirdropTypes.Type> candidates, net.minecraft.util.RandomSource random) {
        var valid = candidates.stream()
                .filter(type -> type.available(level))
                .sorted(Comparator.comparing(type -> type.id().toString())).toList();
        long total = valid.stream().mapToLong(AirdropTypes.Type::weight).sum();
        if (total == 0) return null;
        long choice = Math.floorMod(random.nextLong(), total);
        for (var type : valid) {
            choice -= type.weight();
            if (choice < 0) return type;
        }
        return null;
    }

    public void schedule(MinecraftServer server, long time) {
        if (!AirdropConfig.ENABLED.get()) return;
        int min = AirdropConfig.INTERVAL_MIN_SECONDS.get(), max = AirdropConfig.INTERVAL_MAX_SECONDS.get();
        boolean separate = AirdropConfig.PER_DIMENSION.get();
        if (separate != separateTimers || scheduledMinSeconds != min || scheduledMaxSeconds != max) {
            scheduledMinSeconds = min;
            scheduledMaxSeconds = max;
            separateTimers = separate;
            dimensionTimers.clear();
            nextDimensionScan = nextEventAt = 0;
            setDirty();
        }
        if (separateTimers) {
            if (time >= nextDimensionScan) scheduleDimensions(server, time);
        } else if (nextEventAt == 0) {
            nextEventAt = time + interval(server);
            setDirty();
        } else if (time >= nextEventAt && !atCapacity(server)) {
            nextEventAt = time + (dispatch(server, null) ? interval(server) : 1200);
            setDirty();
        }
    }

    private void scheduleDimensions(MinecraftServer server, long time) {
        // Recheck the allow-list every second, including changes made by a datapack reload.
        nextDimensionScan = time + 20;
        var allowed = new HashSet<ResourceLocation>();
        for (var level : server.getAllLevels()) {
            if (!AirdropConfig.isDimensionAllowed(level)) continue;
            var id = level.dimension().location();
            allowed.add(id);
            if (!dimensionTimers.containsKey(id)) {
                dimensionTimers.put(id, time + interval(server));
                setDirty();
            }
        }
        if (dimensionTimers.keySet().retainAll(allowed)) setDirty();
        // Oldest due first. A full server leaves the other timers pending, without rerolling.
        var due = dimensionTimers.entrySet().stream().filter(entry -> entry.getValue() <= time)
                .sorted(Map.Entry.<ResourceLocation, Long>comparingByValue().thenComparing(Map.Entry::getKey)).toList();
        for (var entry : due) {
            if (atCapacity(server)) break;
            entry.setValue(time + (dispatch(server, entry.getKey()) ? interval(server) : 1200));
            setDirty();
        }
        nextEventAt = dimensionTimers.isEmpty() ? 0 : Collections.min(dimensionTimers.values());
        if (nextEventAt > time) nextDimensionScan = Math.min(nextDimensionScan, nextEventAt);
    }

    private boolean dispatch(MinecraftServer server, ResourceLocation dimension) {
        var players = server.getPlayerList().getPlayers().stream().filter(player -> player.isAlive() && !player.isSpectator()
                && (dimension == null ? AirdropConfig.isDimensionAllowed(player.serverLevel())
                        : dimension.equals(player.serverLevel().dimension().location()))).toList();
        if (players.isEmpty()) return false;
        if (AirdropConfig.PREFER_SURFACE_PLAYERS.get()) {
            var surface = players.stream().filter(p -> p.getBlockY() + 6 >= p.serverLevel().getHeight(
                    net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    p.getBlockX(), p.getBlockZ())).toList();
            if (!surface.isEmpty()) players = surface;
        }
        var player = players.get(server.overworld().random.nextInt(players.size()));
        // Conditions are evaluated at the target player; a failed landing search does not reroll the type.
        var candidates = AirdropTypes.all().values().stream()
                .filter(type -> type.conditions().matches(player.serverLevel(), player.blockPosition())).toList();
        var type = chooseType(player.serverLevel(), candidates);
        if (type == null) return false;
        var ground = AirdropServer.findLanding(player, type);
        if (ground == null || begin(player.serverLevel(), ground, type) == null) return false;
        FlightNotice.send(player.serverLevel(), player, ground);
        return true;
    }
    private long interval(MinecraftServer server) {
        long min = AirdropConfig.INTERVAL_MIN_SECONDS.get();
        long max = AirdropConfig.INTERVAL_MAX_SECONDS.get();
        return (min + Math.floorMod(server.overworld().random.nextLong(), max - min + 1)) * 20L;
    }

    public static AirdropEvents load(CompoundTag tag) {
        AirdropEvents data = new AirdropEvents();
        data.nextEventAt = tag.getLong("next_event_at");
        data.separateTimers = tag.getBoolean("per_dimension_scheduling");
        if (data.separateTimers) {
            var timers = tag.getCompound("dimension_timers");
            for (String key : timers.getAllKeys()) {
                var id = ResourceLocation.tryParse(key);
                if (id != null && timers.getLong(key) > 0) data.dimensionTimers.put(id, timers.getLong(key));
            }
        }
        data.scheduledMinSeconds = tag.contains("interval_min_seconds") ? tag.getInt("interval_min_seconds") : AirdropConfig.INTERVAL_MIN_SECONDS.get();
        data.scheduledMaxSeconds = tag.contains("interval_max_seconds") ? tag.getInt("interval_max_seconds") : AirdropConfig.INTERVAL_MAX_SECONDS.get();
        for (var value : tag.getList("events", 10)) {
            CompoundTag item = (CompoundTag) value;
            try {
                Event event = new Event();
                event.id = item.getUUID("id"); event.planeId = item.getUUID("plane_id");
                event.dimension = new ResourceLocation(item.getString("dimension"));
                event.ground = BlockPos.of(item.getLong("ground"));
                event.flightY = item.contains("flight_y", Tag.TAG_INT)
                        ? item.getInt("flight_y") : event.ground.getY() + AirdropConfig.DEFAULT_AIRCRAFT_HEIGHT;
                event.started = item.getLong("started"); event.deadline = item.getLong("deadline");
                event.stage = Stage.valueOf(item.getString("stage"));
                // Translate old elapsed ages without moving an aircraft or replaying its cargo.
                if (!tag.contains("flight_path_version")) {
                    event.started -= LEGACY_FLIGHT_AGE_OFFSET;
                }
                event.flares = item.getInt("flares"); event.heading = item.getFloat("heading");
                event.cargo = item.getCompound("cargo");
                event.settings = com.prtsnote.airdrop.data.AirdropRules.Settings.load(item.contains("airdrop_settings") ? item.getCompound("airdrop_settings") : event.cargo.getCompound("airdrop_settings"));
                if (!event.cargo.hasUUID("UUID")) throw new IllegalArgumentException("Missing cargo UUID");
                data.events.put(event.id, event);
            } catch (RuntimeException error) { LogUtils.getLogger().error("Invalid saved airdrop event", error); }
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        tag.putInt("flight_path_version", FLIGHT_PATH_VERSION);
        tag.putLong("next_event_at", nextEventAt);
        tag.putBoolean("per_dimension_scheduling", separateTimers);
        var timers = new CompoundTag();
        dimensionTimers.forEach((id, due) -> timers.putLong(id.toString(), due));
        tag.put("dimension_timers", timers);
        tag.putInt("interval_min_seconds", scheduledMinSeconds);
        tag.putInt("interval_max_seconds", scheduledMaxSeconds);
        ListTag list = new ListTag();
        for (Event event : all()) {
            CompoundTag item = new CompoundTag();
            item.putUUID("id", event.id); item.putUUID("plane_id", event.planeId);
            item.putString("dimension", event.dimension.toString()); item.putLong("ground", event.ground.asLong());
            item.putInt("flight_y", event.flightY);
            item.putLong("started", event.started); item.putLong("deadline", event.deadline);
            item.putString("stage", event.stage.name()); item.putInt("flares", event.flares);
            item.putFloat("heading", event.heading); item.put("cargo", event.cargo.copy());
            item.put("airdrop_settings", event.settings.save());
            list.add(item);
        }
        tag.put("events", list);
        return tag;
    }
}

package com.prtsnote.airdrop.config;

import com.mojang.logging.LogUtils;
import com.prtsnote.airdrop.data.AirdropRules;
import com.prtsnote.airdrop.data.AirdropTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Path;
import java.util.List;

public final class AirdropConfig {
    public static final TomlConfig SPEC = new TomlConfig();

    public static final TomlConfig.BooleanValue ENABLED = SPEC.define("", "enabled",
            "Whether automatic airdrop scheduling is enabled.", true);

    public static final TomlConfig.IntValue INTERVAL_MIN_SECONDS = SPEC.defineInRange("", "interval_min_seconds",
            "Minimum interval between automatic delivery starts in seconds. Changing either interval resets the next check.",
            1200, 1, Integer.MAX_VALUE);

    public static final TomlConfig.IntValue INTERVAL_MAX_SECONDS = SPEC.defineInRange("", "interval_max_seconds",
            "Maximum automatic event interval in seconds. Set equal to interval_min_seconds for a fixed interval.",
            1800, 1, Integer.MAX_VALUE);

    public enum Broadcast { OFF, TARGET, DIMENSION, SERVER }

    public static final TomlConfig.EnumValue<Broadcast> BROADCAST = SPEC.defineEnum("", "broadcast_scope",
            "Who receives new flight notices. SERVER includes other dimensions.", Broadcast.TARGET, Broadcast.class);
    public static final TomlConfig.BooleanValue SHOW_DIRECTION = SPEC.define("", "show_direction",
            "Show each recipient the compass direction to the landing site in their own dimension.", true);
    public static final TomlConfig.BooleanValue SHOW_COORDINATES = SPEC.define("", "show_coordinates",
            "Include the exact landing block in flight notices.", false);
    public static final TomlConfig.BooleanValue PER_DIMENSION = SPEC.define("", "per_dimension_scheduling",
            "Run separate automatic timers for allowed dimensions. Each uses the same interval range.", false);
    public static final TomlConfig.IntValue MAX_AIRCRAFT = SPEC.defineInRange("", "max_concurrent_aircraft",
            "Server-wide aircraft limit shared by automatic, command and signal tube flights.", 1, 1, 16);

    public static final TomlConfig.IntValue MIN_DROP_DISTANCE = SPEC.defineInRange("", "min_drop_distance",
            "Minimum horizontal distance from the selected player to the drop point.", 64, 0, 200);

    public static final TomlConfig.IntValue MAX_DROP_DISTANCE = SPEC.defineInRange("", "max_drop_distance",
            "Maximum horizontal distance from the selected player to the drop point.", 150, 0, 200);

    public static final int DEFAULT_AIRCRAFT_HEIGHT = 60;
    public static final int MIN_AIRCRAFT_HEIGHT = 16;
    public static final TomlConfig.IntValue AIRCRAFT_HEIGHT = SPEC.defineInRange("", "aircraft_height",
            "Aircraft and cargo release height in blocks above the landing point. Reduced near the dimension's build ceiling. Applies to new deliveries.",
            DEFAULT_AIRCRAFT_HEIGHT, MIN_AIRCRAFT_HEIGHT, 512);

    public static final TomlConfig.IntValue RARE_CHANCE = SPEC.defineInRange("", "rare_chance_percent",
            "Chance per crate of using its rare variant. Types without a rare definition are unchanged.", 10, 0, 100);

    public static final TomlConfig.BooleanValue PREFER_SURFACE_PLAYERS = SPEC.define("", "prefer_surface_players",
            "Prefer players close to the surface for automatic events. Fall back to all eligible players.", true);
    public static final TomlConfig.BooleanValue AVOID_STEEP_TERRAIN = SPEC.define("", "avoid_steep_terrain",
            "Prefer sites with at most two blocks of relief within two blocks. Fall back to safe sites.", true);
    public static final TomlConfig.BooleanValue ALLOW_LAVA_LANDING = SPEC.define("", "allow_lava_landing",
            "Allow lava when selecting crate landing sites. Liquid landing must also be enabled.", false);

    public static final TomlConfig.BooleanValue ALLOW_LIQUID_LANDING = SPEC.define("", "allow_liquid_landing",
            "Allow crates to land above liquid surfaces without replacing the liquid.", true);

    public static final TomlConfig.ConfigValue<String> SMOKE_COLOR = SPEC.defineString("", "smoke_color",
            "Fallback smoke color for supply crates without an override, as a hexadecimal RGB color (#RRGGBB). Sent by the server with each particle.",
            "#FF0000", value -> value instanceof String color && color.matches("#[0-9a-fA-F]{6}"));

    public static final TomlConfig.BooleanValue AIRBORNE_SMOKE_ENABLED = SPEC.define("", "airborne_smoke_enabled",
            "Emit smoke while a supply crate is descending. Landed crates emit smoke while they contain supplies.", false);

    public static final TomlConfig.ConfigValue<List<? extends String>> ALLOWED_DIMENSIONS = SPEC.defineStringList("", "allowed_dimensions",
            "Dimension IDs or #dimension tags where automatic airdrops and signal tubes may request deliveries. Tags group dimension IDs, not dimension types.",
            List.of("minecraft:overworld"),
            value -> value instanceof String s && s.matches("#?[a-z0-9_.-]+:[a-z0-9/._-]+"));

    public static final TomlConfig.DoubleValue SIGNAL_LOOT_CHANCE = SPEC.defineInRange("signal_tube", "loot_chance",
            "Chance to add one signal tube to a vanilla structure chest loot roll. Zero disables this bonus.", 0.05, 0.0, 1.0);
    public static final TomlConfig.DoubleValue SIGNAL_RANDOM_CHANCE = SPEC.defineInRange("signal_tube", "random_variant_chance",
            "Fraction of bonus signal tubes that have no suffix and request a random type. Other tubes bind a loaded type by its weight.", 0.30, 0.0, 1.0);
    public static final TomlConfig.DoubleValue SIGNAL_RANGE = SPEC.defineInRange("signal_tube", "range",
            "Maximum flare flight distance in blocks before bursting. Collisions burst sooner.", 48.0, 1.0, 256.0);
    public static final TomlConfig.DoubleValue SIGNAL_SPEED = SPEC.defineInRange("signal_tube", "speed",
            "Flare speed in blocks per tick, along the player's aim.", 1.5, 0.25, 4.0);
    public static final TomlConfig.DoubleValue SIGNAL_RADIUS = SPEC.defineInRange("signal_tube", "burst_radius",
            "Burst damage radius in blocks. The burst does not break blocks or create ground fire.", 3.0, 0.1, 8.0);
    public static final TomlConfig.DoubleValue SIGNAL_DAMAGE = SPEC.defineInRange("signal_tube", "damage",
            "Raw burst damage before armour and other damage modifiers; 3 points are 1.5 hearts.", 3.0, 0.0, 100.0);
    public static final TomlConfig.IntValue SIGNAL_BURN_SECONDS = SPEC.defineInRange("signal_tube", "direct_hit_burn_seconds",
            "Fire duration on a directly hit living entity. Nearby burst victims are not ignited.", 5, 0, 60);

    private AirdropConfig() {}

    public static int smokeColor() {
        return Integer.parseInt(SMOKE_COLOR.get().substring(1), 16);
    }

    public static boolean isDimensionAllowed(ServerLevel level) {
        return ALLOWED_DIMENSIONS.get().stream().anyMatch(rule -> AirdropRules.matchesDimension(level, rule));
    }

    public static Path configPath(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("serverconfig/airdrop_supply_drops-server.toml");
    }

    public static void load(MinecraftServer server) {
        SPEC.load(configPath(server));
        validateRelationships();
    }

    public static void reload(MinecraftServer server) {
        load(server);
        if (server.overworld() != null) {
            for (String error : AirdropTypes.validate(server)) {
                LogUtils.getLogger().error("Invalid airdrop configuration: {}", error);
            }
        }
    }

    public static void validateRelationships() {
        if (INTERVAL_MIN_SECONDS.get() > INTERVAL_MAX_SECONDS.get()) {
            throw new IllegalStateException("airdrop interval_min_seconds cannot exceed interval_max_seconds");
        }
        if (MIN_DROP_DISTANCE.get() > MAX_DROP_DISTANCE.get()) {
            throw new IllegalStateException("airdrop min_drop_distance cannot exceed max_drop_distance");
        }
    }
}

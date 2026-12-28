# Airdrop: Supply Drops

<img src="art/logo/airdrop-logo-v1.png" alt="A parachute supply crate trailing red smoke" width="180">

**Aircraft, parachutes, and supplies worth searching for.** Airdrop: Supply Drops brings timed supply deliveries to your Minecraft world, with a block-style aircraft, three bursts of flares, and parachute crates marked by smoke after landing.

## Finding airdrops

By default, a delivery is attempted every **20–30 minutes** in the **Overworld**. A living, non-spectator player is selected, and a safe landing point is sought **64–150 blocks horizontally** from that player's position when the event starts. The aircraft releases its cargo over this fixed point; it does not follow a moving player. Listen for the aircraft and follow the smoke to find the delivery.

The aircraft appears 600 blocks before the landing point, flies at 20 blocks per second, and leaves 400 blocks beyond it. It flies 60 blocks above the landing point by default. Change `aircraft_height` in the world’s server configuration to adjust the flight and cargo release height. At normal 20 TPS, it releases three bursts of flares at 24, 26, and 28 seconds, drops its cargo at 30 seconds, and leaves at 50 seconds. The parachute opens during descent; by default, smoke starts after landing. The server can change its color and enable smoke during descent. Crates can land on water. Automatic site selection excludes lava by default. Visibility depends on client render distance and the server's loaded chunks.

Crates accelerate under gravity after release, slow as the parachute opens, then descend at a steady **2.4 blocks per second**. Client interpolation fills the movement between server updates; landing and cargo transfer remain server-controlled.

The aircraft has a tapered fuselage, six-pane wraparound cockpit glazing with fitted frames, swept wings, detailed engine nacelles and four-bladed propellers. Its 128×128 olive skin and blue-gray glass use repeating surface UVs, with panel seams, small rivets, subtle paint wear and restrained reflections. Exposed red and green navigation lights mark its wing tips, and a steady white tail light remains visible from below. White wing-tip and tail strobes flash twice every 1.5 seconds, with alternating red beacons above and below the fuselage. The lights use emission without directional shading and a soft circular glow so you can follow night deliveries from the ground.

The server allows one aircraft at a time by default. Set `max_concurrent_aircraft` to 1–16 to change the shared limit. Each flight frees its slot at 50 seconds, even if its cargo is still descending. A due automatic check waits for a free slot. If no suitable player, type or landing area is available, the scheduler retries after one minute.

### New in 1.1.0

The selected player now gets a compass direction to the landing site. Server owners can change the audience, enable exact coordinates and give each allowed dimension its own timer. See [multiplayer settings](INTEGRATION.md#flight-notices-and-scheduling).

On the client, edit `config/airdrop_supply_drops-client.toml` to change `smoke_quality` (`HIGH`, `MEDIUM`, `LOW` or `OFF`). Aircraft use simpler models from 128 and 256 blocks away. Set `aircraft_lod = false` to keep the detailed model at all distances.

The aircraft checks loaded terrain when selecting a flight direction. Listen for the engine pitch to fall as it passes overhead. The two cargo doors open before release and the crate slides into the opening. The canopy, lines and load sway together. Landing on land kicks up dust and water landings make a splash.

On landing, the parachute folds down and fades away over about 1.3 seconds.

| Crate | Default smoke | Normal supplies | Rare bonus |
| --- | --- | --- | --- |
| `mineral` | Server default (red) | Coal, nuggets, ingots and occasional diamonds | 2–4 gold ingots |
| `food` | Yellow | Assorted food | 3–5 golden carrots |
| `tools` | Blue | One tool, torches and utility supplies, with a 15% chance of one half-durability gear item | One guaranteed gear item at 75% durability instead of the normal gear roll |
| `treasure` | Purple | 2–5 lapis lazuli, 1–3 experience bottles and a 20% chance of an enchanted book | 4–7 lapis lazuli, 3–5 bottles and a guaranteed enchanted book in total |

Tool crates can include an iron sword, one piece of iron armor or a shield. Each crate contains at most one of these extras. Both treasure variants enchant books at level 8.

The four built-in types each have weight 1. After selecting a type, the server rolls its quality once. By default, 90% of built-in crates are normal and 10% are rare. Look for blue trim and a **[Rare]** title. Changing `rare_chance_percent` affects future rolls only.

Use matching 1.1.0 builds on the client and server. Existing datapacks keep their original loot and appearance unless they opt into rare variants. The two new types change the relative frequency of add-on drops.

## Collecting supplies

Four built-in supply types contain **vanilla items only**. Mineral crates offer coal, copper, iron, gold, and rare diamonds; food crates offer cooked meats and other food. Loot is randomized, with rarer rewards appearing less often and in smaller quantities. The default mineral table has a 1% legendary weight **per roll** and makes 8–14 rolls per crate. Each successful legendary roll awards one diamond; this is not a 1% chance per crate.

Right-click a landed crate to collect supplies from its **27-slot inventory**. You can take items out but cannot store your own items inside. Hoppers cannot insert or extract items. Mining a crate drops **four oak planks** plus any remaining supplies. Silk Touch and Fortune do not change the four-plank yield, and the crate cannot be obtained as an item or with pick-block.

Version 1.0.5 adds landed crates to TACZ's interact-key whitelist tag. With a compatible TACZ version installed, holding a gun and aiming at a crate enables its interaction prompt and configured interact key (normally **O**). See the [TACZ integration notes](INTEGRATION.md#tacz-interact-key-105) for version and validation details.

Landed crates and unclaimed supplies remain indefinitely, including after being emptied, after chunk unloading, and across restarts. A smoke column rises roughly **13 blocks** above the crate, gently broadening with height and fading at the top. Smoke stops when the crate is emptied or **five minutes after landing**, whichever happens first; the crate and supplies remain. Smoke uses an absolute game-tick deadline, so unloading or restarting does not extend it, while pausing singleplayer pauses game time. Older saved crate expiration fields no longer delete crates.

## Customizing a modpack

The generic [entity payload interface](SBW-VEHICLES.md) can suspend a native entity below the parachute and release it for normal use after landing. Superb Warfare delivery types are provided by the **separate Airdrop: Superb Warfare addon**, not this base mod. Installing the base mod and SBW alone does not enable vehicle deliveries. The addon supplies pickup and LAV-150 configurations and requires Air Supply 1.0.16+ and Superb Warfare 0.8.9.2 on Forge 1.20.1. Modpacks can override its definitions through datapacks.

Add your own supply types through datapacks, and use vanilla loot tables to choose items, weights, stack sizes, and independent reward probabilities. Custom tables can reference items from other installed mods. Type definitions support optional mod dependencies, automatic conditions for dimensions, biomes, weather, and time of day, and per-type landing distance and fluid landing settings.

Server configuration controls automatic intervals and allowed dimensions. In `<world>/serverconfig/airdrop_supply_drops-server.toml`, `interval_min_seconds = 1200` and `interval_max_seconds = 1800` give the default random 20–30-minute interval; set both to the same value for a fixed interval. Changing either value resets the pending check when the server config reloads. Resource packs can replace textures, sounds, and translations. Loot and settings are saved when a delivery starts, so `/reload` affects future drops without rerolling existing crates.

See the [modpack integration guide](INTEGRATION.md) and [example datapack](example_datapack). The example adds medical and survival supplies and is installed separately. Datapacks and configuration are the supported integration surface; there is currently no stable Java API or KubeJS event API. TACZ interaction support follows its whitelist contract; in-game behavior and other third-party integrations still need verification with the installed versions.

## Installation and versions

Install the matching **Forge** version, then place the mod JAR in the `mods` folder on both the client and server. Choose the file for your Minecraft version.

| Minecraft | Forge used for development | Java | Source branch |
| --- | --- | --- | --- |
| 1.21.1 | 52.1.0 | 21 | [`master`](https://github.com/FrostLeafKEE/Airdrop-Supply-Drops/tree/master) |
| 1.20.1 | 47.3.0 | 17 | [`forge-1.20.1`](https://github.com/FrostLeafKEE/Airdrop-Supply-Drops/tree/forge-1.20.1) |

**This branch contains Minecraft 1.20.1 source.** Datapacks are version-specific: 1.20.1 uses `loot_tables` and pack format 15; 1.21.1 uses `loot_table` and pack format 48. Use the example from the matching branch.

The internal mod ID is `airdrop_supply_drops`. If upgrading from an early build with the old `airdrop` ID, read the [migration notes](ID-MIGRATION.md) first and back up your world. Back up worlds before upgrading between Minecraft versions as well.

## Configuration and commands

Server configuration is generated at `<world>/serverconfig/airdrop_supply_drops-server.toml`. Modpacks can provide defaults for new worlds in `defaultconfigs/airdrop_supply_drops-server.toml`.

In 1.0.3+, supply conditions and the server's `allowed_dimensions` accept dimension IDs and shared `#dimension` tags. Groups contain dimension IDs and can be extended by datapacks; the default whitelist still contains only the Overworld. See the [dimension-group example](INTEGRATION.md#shared-dimension-groups-103).

Commands require operator permission level 2 or cheats in singleplayer:

| Command | Purpose |
| --- | --- |
| `/airdrop_supply_drops list` | List loaded supply types. |
| `/airdrop_supply_drops validate` | Check loaded definitions and loot references. |
| `/airdrop_supply_drops spawn airdrop_supply_drops:mineral` | Start a mineral delivery with aircraft and parachute. |
| `/airdrop_supply_drops spawn airdrop_supply_drops:food` | Start a food delivery. |
| `/airdrop_supply_drops crate airdrop_supply_drops:food` | Place a food crate two blocks ahead for testing. |
| `/airdrop_supply_drops status` | Show active event IDs, phases, and positions. |
| `/airdrop_supply_drops cancel <event-uuid>` | Cancel a pending delivery; completed event records have already retired. |

`spawn` and `crate` require a player. They bypass automatic spawning conditions and the global dimension whitelist while preserving placement safety and type settings. `spawn` requires a free aircraft slot. `crate` places a block directly. Run `/reload` before `validate` after editing datapack files.

## Building from source

Client resource packs can replace the parachute canopy and suspension rig. Normal and material maps for crates, aircraft, parachutes, cords and signal tubes are bundled in LabPBR 1.3 format and are used automatically by compatible shaders; ordinary rendering uses the diffuse textures. See [the model and material guide](PARACHUTE-PBR.md) for Blockbench projects, override paths, the example resource pack and shader requirements.

Install **JDK 17** for this branch and set `JAVA_HOME`. The Gradle wrapper downloads tools and dependencies on its first run.

```sh
./gradlew build
./gradlew runGameTestServer
./gradlew releaseSources releaseExampleDatapack
```

On Windows, use `gradlew.bat` instead of `./gradlew`. Outputs are written to `build/libs`. `runClient` launches a development client; `runServer` launches a development server. GameTest fixtures and checks are excluded from the release JAR. Automated checks do not replace in-game testing; multiplayer gameplay validation remains limited.

Report bugs through [GitHub Issues](https://github.com/FrostLeafKEE/Airdrop-Supply-Drops/issues), including game/Forge/mod versions, reproduction steps, and relevant logs. Contributions through pull requests are welcome.

## Credits and license

Created by **FrostLeafKEE**. Licensed under **LGPL-3.0-only**; see [LICENSE](LICENSE). Texture sources and rebuild instructions are in [art](art/README.md), and original procedural sound sources are in [audio](audio/README.md).

## Signal tubes

Single-use signal tubes request random or type-bound deliveries and spawn as rare bonuses in vanilla structure chests. They have no default recipe. See [signal tube settings and commands](SIGNAL-TUBE.md).

Custom integrations can select independent crate and parachute assets using a namespaced `appearance` ID; see [MODEL-APPEARANCES.md](MODEL-APPEARANCES.md) (1.0.14+). Legacy mineral/food definitions remain compatible.

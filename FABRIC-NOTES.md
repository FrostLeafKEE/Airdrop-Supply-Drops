# Airdrop: Supply Drops — Fabric 1.20.1 (v1.1.0)

Ported from Forge `forge-1.20.1` (`1.1.0`) to Fabric Loader `0.18.4` / Fabric API `0.92.5+1.20.1` (Java 17 bytecode, Loom `1.11.8` — run Gradle on JVM 21).

## Build
```bash
JAVA_HOME=/path/to/jdk-21 ./gradlew build
```
Output: `build/libs/airdrop_supply_drops-1.1.0+fabric-1.20.1.jar`

## Key Differences from Forge
- **Config (`config/TomlConfig.java`):** Zero external dependencies. Keeps identical TOML paths (`<world>/serverconfig/airdrop_supply_drops-server.toml` and `config/airdrop_supply_drops-client.toml`), sections, keys, defaults, and range validation.
- **Registries & Menu:** Direct `Registry.register(BuiltInRegistries.*, ...)` and vanilla `MenuType`.
- **Entities:** `NetworkHooks.getEntitySpawningPacket` replaced with `ClientboundAddEntityPacket`. `FallingAirdrop` ticket restored via `ServerEntityEvents.ENTITY_LOAD` (`onServerLoaded`).
- **Entity Airdrop `fill_energy`:** Field preserved in JSON/NBT for datapack and save compatibility; Forge Energy (`ForgeCapabilities.ENERGY`) call removed since Fabric has no built-in energy API.
- **Loot Injection (`loot/SignalTubeLootModifier.java`):** Fabric `LootTableEvents.MODIFY` (`v2`) with dynamic `ChanceCondition` and `BindFunction` (`minecraft:chests/*`, regardless of `source.isBuiltin()`).
- **Crate Rendering & LabPBR:** `AirdropCrateBlockEntity` implements `RenderAttachmentBlockEntity`; `AirdropCrateModel` extends `ForwardingBakedModel` via `ModelLoadingPlugin`.
- **Landing Canopy Fade (`client/LandingCanopy.java`):** Added `emitQuadWithAlpha` helper for 1.20.1 `VertexConsumer` compatibility (alpha fade during fold/fade animation).
- **Mixins:** Single client mixin (`SoundEngineMixin` injecting at `SoundEngine.reload` TAIL to clear smoke sound loops).

## Compatibility and configuration
- This build requires Minecraft 1.20.1 exactly.
- When settings are missing, the loader adds their defaults while preserving existing text, including comments and custom keys. It first backs up the original file as `.bak`, using `.bak.1`, `.bak.2` and so on if needed.
- Read errors leave the file untouched. If the loader cannot safely insert a setting, it uses the default for that missing setting in memory.

## Verification
- `gradlew.bat build` passed all five regression tests. The packaged JAR declares the exact Minecraft version and contains no test classes.
- A separate local Fabric test harness passed four server GameTests. Both the harness and its test worlds stay outside the release JAR.
- A development client in a fresh world verified client and server configuration upgrades, dungeon loot, aircraft and cargo, crate appearance and smoke. After a resource reload, the crate still emitted smoke with a single sound loop.
- Multiplayer synchronization and visuals with a LabPBR shader pack remain unverified.

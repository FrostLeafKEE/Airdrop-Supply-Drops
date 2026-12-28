# Airdrop: Supply Drops — Fabric 1.21.1 (v1.1.0)

Ported from Forge `master` (`1.1.0+1.21.1`) to Fabric Loader `0.18.4` / Fabric API `0.116.7+1.21.1` (Java 21, Loom `1.11.8`).

## Build
```bash
./gradlew build
```
Output: `build/libs/airdrop_supply_drops-1.1.0+fabric-1.21.1.jar`

## Key Differences from Forge
- **Config (`config/TomlConfig.java`):** Zero external dependencies. Keeps identical TOML paths (`<world>/serverconfig/airdrop_supply_drops-server.toml` and `config/airdrop_supply_drops-client.toml`), sections, keys, defaults, and range validation.
- **Registries & Menu:** Direct `Registry.register(BuiltInRegistries.*, ...)` and vanilla `MenuType`.
- **Loot Injection (`loot/SignalTubeLootModifier.java`):** Fabric `LootTableEvents.MODIFY` (`v3`) with dynamic `ChanceCondition` and `BindFunction` (`minecraft:chests/*`, regardless of `source.isBuiltin()`).
- **Crate Rendering & LabPBR:** `AirdropCrateBlockEntity` implements `RenderAttachmentBlockEntity`; `AirdropCrateModel` extends `ForwardingBakedModel` via `ModelLoadingPlugin`.
- **BlockEntity Sync:** `loadAdditional` handles `smoking` / `appearance` client updates and calls `level.sendBlockUpdated(...)`.
- **FallingAirdrop Ticket:** Restored via `ServerEntityEvents.ENTITY_LOAD` (`onServerLoaded`).
- **Mixins:** Single client mixin (`SoundEngineMixin` injecting at `SoundEngine.reload` TAIL to clear smoke sound loops).

## Verification Status
- `gradlew.bat build --no-daemon`: PASS
- Bytecode / JAR checks: 0 `net/minecraftforge` refs, no `mods.toml`, valid `fabric.mod.json`, valid `airdrop_supply_drops-refmap.json`.
- **Not yet tested:** Live Fabric client/server runtime tests (smoke rendering, PBR shader pack compatibility, datapack reload, multiplayer sync, Signal Tube loot chests, SoundEngine reload).

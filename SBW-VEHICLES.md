# Superb Warfare vehicle airdrops (Forge 1.20.1)

Air Supply 1.0.16+ provides a generic entity delivery interface. Pickup and LAV-150 deliveries for Superb Warfare 0.8.9.2 on Forge 1.20.1 are supplied by the **separate Airdrop: Superb Warfare addon** (`sbw_airdrops`), with its own project, JAR and version. Install the base mod, addon, SBW and SBW's normal dependencies on **both client and server**. No separate datapack is needed. Run `/airdrop_supply_drops validate` to check the active definitions.

The base mod does not bundle or require SBW and contains no SBW delivery types. Installing SBW alone does not add vehicle rewards. The addon requires both the base mod and SBW; when installed, its two types join natural airdrops and random signal tubes.

The canonical JSON files are in the addon's `src/main/resources/data/sbw_airdrops/airdrop_types/`, outside this base project. Modpacks can override the same paths through a datapack. Remove the earlier preview datapack if you want to use the addon's defaults. JSON changes require `/reload`. Replace the earlier integrated 1.0.15 build with base 1.0.16 to ensure the base itself no longer supplies vehicle types.

```mcfunction
/airdrop_supply_drops spawn sbw_airdrops:pickup
/airdrop_supply_drops spawn sbw_airdrops:armored_car
/airdrop_supply_drops signal sbw_airdrops:pickup
```

`spawn` selects a suitable landing zone around the player and runs the normal aircraft delivery. `signal` gives a signal tube bound to that delivery type. Natural events and random signal tubes also include enabled vehicle types through the existing weighted selection. The `crate` command is only for crate payloads.

## Type definition

```json
{
  "schema_version": 1,
  "display_name": {"text": "SBW Pickup"},
  "weight": 1,
  "required_mods": ["superbwarfare"],
  "appearance": "mineral",
  "payload": {
    "type": "entity",
    "entity": "superbwarfare:sodayo_pick_up",
    "width": 4,
    "length": 9,
    "height": 3,
    "parachute_scale": 2.5,
    "attachments": [[-0.7, 1.1, -1.4], [-0.7, 1.1, 1.4], [0.7, 1.1, -1.4], [0.7, 1.1, 1.4]],
    "fill_energy": true,
    "nbt": "{Locked:0b}"
  },
  "conditions": {"dimensions": ["minecraft:overworld"]},
  "settings": {"min_drop_distance": 64, "max_drop_distance": 150}
}
```

- An omitted `payload` preserves the existing loot-crate format and its required `loot_table`. Entity payloads must not include `loot_table`.
- `entity` is a registered entity ID. The first version targets land vehicles; water and unsupported terrain are rejected.
- `width` and `length` (1–32 blocks) define the complete landing footprint along world X/Z, including wheels/body overhang; `height` (1–16) defines its clearance. Vehicles land facing the fixed native yaw 0. Use a conservative footprint that contains the real model/collision shape.
- `parachute_scale` (1–8, default 2) enlarges the selected appearance's canopy. `appearance` still selects the canopy/rig resources and can reference custom appearance IDs.
- `attachments` supplies four suspension points in blocks relative to the entity origin (ground center), ordered X-/Z-, X-/Z+, X+/Z-, X+/Z+. These are separate from the conservative landing footprint, so cords can end on the actual vehicle body. Points must remain inside the footprint. If omitted, four inset attachment points are derived from its size.
- `fill_energy` (default false) supplies energy through the entity's Forge Energy capability. The examples enable this so the delivered vehicle has energy for driving. SBW's normal energy consumption still applies.
- `nbt` is an optional SNBT string (up to 16384 characters), merged into a newly created entity's native saved defaults before takeoff. It can set SBW inventory, ammunition, skins and other properties using the **installed SBW version's own NBT format**. The examples do not supply ammunition or infinite-energy items.
- Identity, position, motion, passengers, dimension, gravity and fall-distance fields are reserved. Air Supply creates a stable delivery UUID itself. Player entities and Air Supply's own entities are not payloads.

## Flight and persistence

The falling entity contains a frozen snapshot of the native entity, including its UUID and initial data. The client uses the installed mod's own entity renderer for the suspended vehicle; it does not add a live vehicle to the world or tick its engine/physics during descent. This avoids conflicting gravity and prevents boarding/firing in flight. No SBW code or art is copied into Air Supply.

At touchdown, Air Supply rechecks the entire dry, supported footprint and headroom, creates the native vehicle once with zero drop velocity/fall distance, then removes the carrier and parachute. The delivered entity belongs to SBW and can be used normally; Air Supply's crate expiry, inventory and smoke lifecycle do not apply. Cancelling a completed delivery does not remove the player's vehicle.

Changing datapacks or running `/reload` affects new events; an in-flight snapshot survives save/restart independently of the type file. Recovery uses the same native UUID and checks for an already delivered entity before spawning. If the landing zone becomes obstructed after release, delivery is cancelled without overwriting blocks or containers.

The sample requires a reasonably flat, open area. The existing player distance, aircraft flight gate, terrain-relative flight height, approach/departure and scheduling configuration remain in effect. Larger vehicles may need a larger canopy/footprint and more open terrain. Other mods' entities use the same interface but require their own rendering, geometry and gameplay validation.

## Development verification

The local QA properties `-PsbwRuntime=<directory>` and `-PvehicleCheck=save|resume|drive|armored` are for testing the official SBW 0.8.9.2 Forge artifact and Kotlin for Forge 4.12.0. They are opt-in; runtime dependencies and QA code are excluded from the production mod JAR. `save` and `resume` perform an actual client/world restart during a pickup delivery; `drive` reopens the delivered pickup and `armored` tests a LAV-150 delivery. The isolated QA world is copied from a development fixture before these runs. The probe must never be pointed at a player's real world.

The native checks use normal SBW interaction and its own `MOVE_FORWARD` key mapping to send driving controls. Vanilla's separate `keyUp` mapping does not drive SBW vehicles. Headless regression tests run both without SBW (optional definitions skipped) and with SBW (native payload defaults/energy plus the full existing suite). See the delivered verification notes for the actual checks run; source compatibility is not a promise that every SBW vehicle or every SBW release has been tested.

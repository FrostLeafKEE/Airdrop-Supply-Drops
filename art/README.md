# Artwork sources

The mod uses a block-style aircraft, wooden crates with blue mineral, orange food, teal tool and purple treasure labels, and an ivory/red parachute. Models are defined in Java or block-model JSON under `src/main/`; textures are under `src/main/resources/assets/airdrop_supply_drops/textures/`.

The 1.0.4 aircraft mesh is defined in `AircraftAppearance.java`: octagonal fuselage sections, sloped cockpit panels, swept wings and stabilizers, engine nacelles, exhausts, four-bladed propellers, cargo-ramp ribs, gear fairings and antennas. Geometry and outward normals are computed once and reused by the renderer with six aircraft materials.

In 1.0.7 the cockpit uses six framed panes: two central windshield panes, two forward corner panes and two pilot side windows. Their vertices follow the same fuselage section rings and surface triangles as the hull, with a small outward offset to avoid z-fighting. Glazing is triangulated into planar faces instead of using warped side quads. This removes the floating side-window edge and makes the windshield continue around the nose. Aircraft textures, cargo windows, flight timing and lights are unchanged.

In 1.0.8 the body and glass materials are 128×128 tiles. The olive skin has cleaner panel seams, small rivets and restrained paint wear; blue-gray glass has a subtle reflection without a painted window frame. The independent AI-generated sources are `source/aircraft-body-v2.png` and `source/aircraft-glass-v2.png`; the exact prompts and tool provenance are retained in [source/aircraft-texture-prompts.md](source/aircraft-texture-prompts.md). Frame and rubber retain their original 64×64 images. Aircraft surface UVs are cached with the mesh and project model-space coordinates onto each face's dominant plane, with one tile per four model blocks. Long panels repeat instead of stretching a full image, and degenerate triangle vertices share UVs. Light sprites retain their original full-image UVs. The mesh and gameplay are unchanged.

Seven light fixtures use Minecraft's white texture and soft particle sprite through an emissive render pass. Navigation lights stay on; wing-tip strobes produce two 100 ms flashes every 1.5 seconds at 20 TPS, with the tail strobe offset by 100 ms. Upper and lower red beacons pulse in alternation. Timing follows the synchronized, smoothed flight age and resumes with the saved entity age. The fixtures are visual effects; they emit no particles and require no extra position or flash packets.

The texture atlas, `source/supply-atlas.png`, and logo, `logo/airdrop-logo-v1.png`, were created with AI image-generation tools for this project. The atlas is retained as an editable source. Its three unused material-icon cells are not exported; the mod adds no resource items.

The current AI-generated source atlas is `source/materials-v3.png`. In row order it contains oak, a braced lid, weathered steel and cobalt-painted steel, followed by four enamel labels, ivory and red ripstop, braided cord, brushed steel, olive panels, ribs, a heat-stained engine finish and a graphite blade finish. The raised tool and treasure inlays sample ivory enamel from the food icon. The original atlas supplies rubber, latch and smoke. Cockpit glass uses the v2 artwork.

Rebuild from the repository root on Windows with PowerShell, Python, Pillow and NumPy:

```powershell
powershell -ExecutionPolicy Bypass -File art/build-textures.ps1
python art/build-signal-tube.py
python art/build-parachute.py
python art/build-pbr.py
```

The body tile is 256×256, the other materials are 128×128 and the smoke sprite remains 32×32. Aircraft resource-pack replacements should tile and keep texture metadata `clamp: false` (the default), because UVs repeat beyond the 0–1 range.

Artwork uses the project's LGPL-3.0-only license. See [LICENSE](../LICENSE).

Configurable smoke uses Minecraft's white `minecraft:generic_7` particle sprite, tinted with RGB data sent by the server. The original red sprite remains as an artwork source but is no longer selected by default. Resource packs can override `assets/airdrop_supply_drops/particles/red_smoke.json`; use a neutral grayscale sprite to preserve configurable colors.
## PBR and editable parachute

`build-pbr.py` generates 46 LabPBR 1.3 normal/material data maps from 23 albedo textures, using separate wood, painted metal, iron, glass, rubber and cloth profiles. It leaves albedo unchanged. Requires Python, Pillow and NumPy; material profiles and hashes are recorded in `pbr-materials.json`. Run it after rebuilding or replacing the albedo textures.

`build-parachute.py` rebuilds the original five-panel Java canopy model, the embedded-texture Blockbench project at `source/parachute_canopy.bbmodel`, and the separate nine-panel example resource pack. These are the mod's existing ivory/red design; TACZ collaboration assets are not included. See [PARACHUTE-PBR.md](../PARACHUTE-PBR.md) for coordinates, suspension attachment points and shader requirements.

## Rectangular signal tube

Editable model: `source/signal_tube.bbmodel`; generated by `build-signal-tube.py`. Four original image-generated diffuse tiles, with technical PBR companions from `build-pbr.py`. [Source prompt](source/signal-tube-texture-prompts.md). The final model uses thirteen axis-aligned cuboids, including a hollow square mouth and five square grip ribs.

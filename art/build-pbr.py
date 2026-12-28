"""Rebuild bundled LabPBR 1.3 data maps from the mod's existing albedo art.

Requires Python, Pillow and NumPy. No creative/source albedo images are changed.
Normal B is ambient occlusion (not normal Z); specular A is zero emission.
"""
from pathlib import Path
import hashlib
import json
import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
TEXTURES = ROOT / "src/main/resources/assets/airdrop_supply_drops/textures"
# Profile parameters: surface class, linear roughness, porosity/SSS byte, relief scale.
PROFILES = {
    "crate_wood": ("wood", .81, 29, .080),
    "crate_lid": ("wood", .76, 25, .073),
    "crate_metal": ("steel", .45, 0, .052),
    "crate_rare_metal": ("cobalt_paint", .33, 0, .050),
    "crate_latch": ("iron", .21, 0, .050),
    "crate_inlay": ("enamel", .37, 0, .006),
    **{f"crate_{name}": ("badge", .48, 0, .036)
       for name in ("mineral", "food", "tools", "treasure")},
    "aircraft_body": ("olive_paint", .57, 0, .026),
    "aircraft_frame": ("olive_paint", .52, 0, .038),
    "aircraft_propeller": ("graphite_paint", .49, 0, .027),
    "aircraft_engine": ("heat_stained_steel", .39, 0, .034),
    "aircraft_glass": ("glass", .045, 0, .002),
    "aircraft_rubber": ("rubber", .93, 8, .028),
    "canopy_ivory": ("nylon", .83, 113, .043),
    "canopy_red": ("nylon", .84, 102, .043),
    "canopy_cord": ("braid", .88, 75, .051),
    "signal_body": ("tube_paint", .66, 0, .030),
    "signal_label": ("tube_paint", .66, 0, .030),
    "signal_metal": ("brushed_steel", .32, 0, .029),
    "signal_dark": ("rubber", .93, 6, .035),
}


def generate(path, material, roughness, porosity_sss, relief):
    rgb = np.asarray(Image.open(path).convert("RGB"), dtype=np.float32) / 255
    luma = rgb @ np.array([.2126, .7152, .0722], dtype=np.float32)
    height, width = luma.shape
    y, x = np.mgrid[:height, :width]
    u, v = (x + .5) / width, (y + .5) / height
    chroma = np.ptp(rgb, axis=2)
    # Wrap before blurring so entity panel seams do not create artificial borders.
    padded = Image.fromarray(np.uint8(np.pad(luma, 6, mode="wrap") * 255))
    def blur(radius):
        return np.asarray(padded.filter(ImageFilter.GaussianBlur(radius)), dtype=np.float32)[6:-6, 6:-6] / 255

    fine, broad = blur(.75), blur(2)
    detail = luma - fine
    groove = np.maximum(broad - fine, 0)
    profile = (fine - .5) * .45 + detail * .95 - groove
    rough = roughness - .26 * detail + .3 * groove
    specular = np.zeros((height, width, 4), dtype=np.uint8)
    specular[:, :, 1] = 8 if material == "rubber" else 10
    specular[:, :, 2] = porosity_sss
    steel = (chroma < .105) & (luma > .36)
    if material == "wood":
        # Neutral nail heads rise above the plank, dark recesses remain porous.
        profile += .27 * steel + .55 * (fine - broad)
        rough += .11 * (.45 - fine)
    elif material == "badge":
        # Keep the white and ivory center graphics out of the bare-metal mask.
        rim = np.minimum.reduce([u, 1-u, v, 1-v]) < .14
        steel &= rim
        ink = ~rim & (luma > .73)
        profile = np.where(rim, profile + .26 * steel, .05 * ink + .035 * detail)
        rough[~rim] = np.where(ink[~rim], .37, roughness)
    elif material == "steel":
        rust = (rgb[:, :, 0] - rgb[:, :, 2]) > .075
        steel = ~rust
        rough[rust] = .86
        specular[rust, 2] = 27
        profile += .12 * rust
    elif material in ("iron", "brushed_steel", "heat_stained_steel"):
        steel = np.ones_like(luma, dtype=bool)
        if material == "brushed_steel":
            grain = luma - (np.roll(luma, 1, 0) + np.roll(luma, -1, 0)) / 2
            profile += grain
            rough -= .4 * grain
        elif material == "heat_stained_steel":
            # Blue/brown temper bands and dark oily streaks have different gloss.
            rough += .44 * chroma - .14 * (fine < .30)
    elif material == "tube_paint":
        if path.stem == "signal_label":
            ink = (u > .26) & (u < .77) & (v > .33) & (v < .68) & (luma < .17)
            rough[ink] = .82
            profile[ink] = -.06
    elif material in ("olive_paint", "graphite_paint", "cobalt_paint"):
        profile += .15 * steel
    else:
        steel[:] = False
        if material == "nylon":
            # A four-texel weave survives the central difference used for normals.
            weave = np.sin(x * np.pi / 2) * np.cos(y * np.pi / 2)
            seams = (np.abs(v - .48) < .036) | (np.abs(np.abs(u - .5) - .37) < .036)
            thread = seams & (luma > (.76 if path.stem == "canopy_ivory" else .50))
            profile += .07 * weave + .22 * thread + .42 * (broad - .5)
            rough[thread] = .64
            specular[seams, 2] = 78
        elif material == "braid":
            profile += 1.3 * (fine - broad)
        elif material == "glass":
            rough = roughness + .022 * (1 - fine)
    if material not in ("steel", "iron", "brushed_steel", "heat_stained_steel"):
        rough[steel] = np.clip(.36 - .2 * luma[steel], .16, .32)
    specular[steel, 1] = 230
    specular[steel, 2] = 0
    specular[:, :, 0] = np.uint8(np.rint((1 - np.sqrt(np.clip(rough, .04, .99))) * 255))

    # Shallow parallax and DirectX XY normals. Keep clear glass near full height.
    surface = np.clip(1 - relief * (.44 - profile), .90, 1)
    dx = (np.roll(surface, -1, 1) - np.roll(surface, 1, 1)) * width * .16
    dy = (np.roll(surface, -1, 0) - np.roll(surface, 1, 0)) * height * .16
    normal = np.stack((-dx, -dy, np.ones_like(dx)), axis=-1)
    normal /= np.linalg.norm(normal, axis=-1, keepdims=True)
    normal_map = np.zeros_like(specular)
    normal_map[:, :, :2] = np.uint8(np.rint((normal[:, :, :2] * .5 + .5) * 255))
    ao = 1 - np.clip(groove * relief * 15, 0, .24)
    if material == "badge":
        ao[~rim] = 1
    normal_map[:, :, 2] = np.uint8(np.rint(ao * 255))
    normal_map[:, :, 3] = np.uint8(np.rint(surface * 255))
    # Non-emissive data must survive saving despite zero alpha.
    records = {}
    for suffix, data in [("_n", normal_map), ("_s", specular)]:
        output = path.with_stem(path.stem + suffix)
        Image.fromarray(data).save(output)
        assert np.array_equal(np.asarray(Image.open(output)), data), output
        records[suffix] = hashlib.sha256(output.read_bytes()).hexdigest()
    return {"material": material, "metal_pixels": int(steel.sum()), "roughness": roughness, "relief": relief,
            "porosity_or_sss": porosity_sss, "size": [width, height],
            "albedo_sha256": hashlib.sha256(path.read_bytes()).hexdigest(), "maps_sha256": records}


def main():
    manifest = {"format": "lab-pbr/1.3", "emission": 0, "textures": {}}
    for folder in ["block", "entity", "item"]:
        for path in sorted((TEXTURES / folder).glob("*.png")):
            if path.stem in PROFILES:
                manifest["textures"][f"{folder}/{path.name}"] = generate(path, *PROFILES[path.stem])
    assert len(manifest["textures"]) == len(PROFILES)
    (ROOT / "art/pbr-materials.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(f"Built {len(PROFILES) * 2} LabPBR maps; albedo unchanged; lossless channels verified")


if __name__ == "__main__":
    main()

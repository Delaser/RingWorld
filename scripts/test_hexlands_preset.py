"""Fast checks for the optional HexLands Updated preset. No game installation required."""

import json
import math
from pathlib import Path
import unittest


PACK = Path(__file__).resolve().parents[1] / "examples/ringworld-hexlands"
PRESET = Path("data/ringworld/worldgen/world_preset/hexlands.json")
RINGS = ((2048, 128), (16384, 256), (32768, 512))


def load(relative):
    return json.loads((PACK / relative).read_text(encoding="utf-8"))


def axial(x, z, settings):
    """Match Hex.blockToHex's floating-point order and Java half-up rounding."""
    scale = settings["biome_scale"]
    size = scale * settings["hex_size"]
    q = (2 / 3) * (x * scale) / size
    r = ((-1 / 3) * (x * scale) + (math.sqrt(3) / 3) * (z * scale)) / size
    s = -q - r
    a, b, d = (math.floor(v + 0.5) for v in (q, r, s))
    dq, dr, ds = abs(a - q), abs(b - r), abs(d - s)
    if dq > max(dr, ds):
        a = -b - d
    elif dr > max(dq, ds):
        b = -a - d
    return a, b


def coordinates(x, z, settings):
    """Both the rounded climate centre and the terrain offset matter."""
    scale = settings["biome_scale"]
    size = scale * settings["hex_size"]
    q, r = axial(x, z, settings)
    cx = math.floor(size * (1.5 * q) + 0.5)
    cz = math.floor(size * ((math.sqrt(3) / 2) * q + math.sqrt(3) * r) + 0.5)
    return q, r, cx, cz, int(x - cx / scale), int(z - cz / scale)


class HexlandsPresetTest(unittest.TestCase):
    def setUp(self):
        self.dimensions = load(PRESET)["dimensions"]
        self.settings = self.dimensions["minecraft:overworld"]["generator"]["hex_settings"]

    def test_only_the_new_overworld_preset_selects_hexlands(self):
        tag = load("data/minecraft/tags/worldgen/world_preset/normal.json")
        self.assertEqual(tag, {"values": ["ringworld:hexlands"]})
        self.assertEqual(set(self.dimensions), {"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"})
        for dimension, data in self.dimensions.items():
            expected = "hexlands:hexlands" if dimension == "minecraft:overworld" else "minecraft:noise"
            self.assertEqual(data["generator"]["type"], expected)

    def test_legacy_overlay_requests_height_first_and_old_block_state_syntax(self):
        meta = load("pack.mcmeta")
        self.assertEqual((meta["pack"]["min_format"], meta["pack"]["max_format"]), (101, 129))
        overlay, = meta["overlays"]["entries"]
        self.assertEqual((overlay["min_format"], overlay["max_format"]), (101, 107))
        legacy = load(Path(overlay["directory"]) / PRESET)["dimensions"]
        generator = legacy["minecraft:overworld"]["generator"]
        source = generator["biome_source"]
        self.assertEqual(source["preset"], "ringworld:overworld_height_first")
        alias = load("data/ringworld/worldgen/multi_noise_biome_source_parameter_list/overworld_height_first.json")
        self.assertEqual(alias, {"preset": "minecraft:overworld"})
        source["preset"] = alias["preset"]
        cap = generator["hex_settings"]["bottom_border"]
        cap["state"] = cap["state"]["Name"]
        self.assertEqual(legacy, self.dimensions)

    def test_cap_ignores_nonperiodic_hex_random_seed(self):
        cap = self.settings["bottom_border"]
        self.assertEqual(cap["min_height"], cap["max_height"])
        self.assertEqual(cap["min_height"], 64)
        self.assertEqual(cap["state"], "minecraft:cobblestone")
        self.assertEqual(self.settings["hex_border_threshold"], 0.92)

    def test_radius_alone_would_flip_the_tie_at_half_a_lap(self):
        # At the default scale, two copies of the same block select opposite Z centres.
        def centres(settings):
            return [coordinates(1024 + lap * 2048, 0, settings)[3] for lap in (0, -4)]

        self.assertEqual(centres(dict(self.settings, biome_scale=32)), [1113, -1113])
        self.assertEqual(centres(self.settings), [1148, 1148])

    def test_cell_identity_across_seam_and_at_rounding_ties(self):
        # A horizontal lattice period advances axial (q,r) by (2,-1).
        for c, width in RINGS:
            pairs = c / (3 * self.settings["hex_size"])
            self.assertEqual(pairs, 17 * (c // 2048))
            scale = self.settings["biome_scale"]
            self.assertEqual(scale, int(scale))
            for x in (-41, -1, 0, 1, 41, 1024, c - 1):
                for z in range(-width // 2, width // 2):
                    q, r, cx, cz, dx, dz = coordinates(x, z, self.settings)
                    for lap in (-4, -1, 1, 3):
                        self.assertEqual(
                            coordinates(x + lap * c, z, self.settings),
                            (q + 2 * lap * pairs, r - lap * pairs, cx + lap * c * scale, cz, dx, dz),
                            (c, x, z, lap),
                        )


if __name__ == "__main__":
    unittest.main()

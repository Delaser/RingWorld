"""Fast checks for the optional Hexlands preset. No game installation required."""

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


class HexlandsPresetTest(unittest.TestCase):
    def setUp(self):
        self.dimensions = load(PRESET)["dimensions"]
        self.settings = self.dimensions["minecraft:overworld"]["generator"]["hex_settings"]

    def test_only_the_new_overworld_preset_selects_hexlands(self):
        tag = load("data/minecraft/tags/worldgen/world_preset/normal.json")
        self.assertEqual(tag, {"values": ["ringworld:hexlands"]})
        for dimension, data in self.dimensions.items():
            expected = "hexlands:hexlands" if dimension == "minecraft:overworld" else "minecraft:noise"
            self.assertEqual(data["generator"]["type"], expected)

    def test_height_first_alias_keeps_the_overworld_biome_list(self):
        source = self.dimensions["minecraft:overworld"]["generator"]["biome_source"]
        self.assertEqual(source["preset"], "ringworld:overworld_height_first")
        alias = load("data/ringworld/worldgen/multi_noise_biome_source_parameter_list/overworld_height_first.json")
        self.assertEqual(alias, {"preset": "minecraft:overworld"})

    def test_pack_matches_the_game_version(self):
        self.assertEqual(load("pack.mcmeta")["pack"]["pack_format"], 48)

    def test_cap_ignores_nonperiodic_hex_random_seed(self):
        cap = self.settings["bottom_border"]
        self.assertEqual(cap["min_height"], cap["max_height"])
        self.assertEqual(cap["min_height"], 64)
        self.assertEqual(cap["state"], {"Name": "minecraft:cobblestone"})
        self.assertEqual(self.settings["hex_border_threshold"], 0.92)

    def test_cell_identity_across_seam_and_at_rounding_ties(self):
        # A horizontal lattice period advances axial (q,r) by (2,-1).
        for c, width in RINGS:
            pairs = c / (3 * self.settings["hex_size"])
            self.assertEqual(pairs, 17 * (c // 2048))
            scale = self.settings["biome_scale"]
            self.assertEqual(scale, int(scale))
            for x in (-41, -1, 0, 1, 41, 1024, c - 1):
                for z in range(-width // 2, width // 2):
                    q, r = axial(x, z, self.settings)
                    for lap in (-4, -1, 1, 3):
                        self.assertEqual(
                            axial(x + lap * c, z, self.settings),
                            (q + 2 * lap * pairs, r - lap * pairs),
                            (c, x, z, lap),
                        )


if __name__ == "__main__":
    unittest.main()

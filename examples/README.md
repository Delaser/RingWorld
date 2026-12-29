# HexLands Updated on a new RingWorld

[Issue #350](https://github.com/Delaser/RingWorld/issues/350) concerns a cliff
where the last block of a ring meets the first. [This optional data pack](ringworld-hexlands)
adds the world preset `ringworld:hexlands`. It selects the HexLands generator
for the Overworld only. The Nether and End keep the normal generators and
RingWorld keeps its own Nether setting.

**Use a new save.** An existing world records its own generator and hex
settings. Changing `level-type` cannot stitch terrain already on disk.
Keep an existing save on its original generator and create another world
to try the aligned grid. The pack leaves the built-in presets alone.

## Tested combinations

Use a RingWorld build from this checkout and the data pack from the same
revision. The dedicated server tests used Fabric Loader 0.20.1 without
other terrain mods. These combinations refer to local builds.

| Minecraft | Fabric API | [HexLands Updated](https://modrinth.com/mod/hexlands-updated) |
| --- | --- | --- |
| 26.1.2 | 0.155.5+26.1.2 | [6.3.0+26.1](https://modrinth.com/mod/hexlands-updated/version/OgZMoAw1) |
| 26.2 | 0.161.2+26.2 | [6.3.0+26.1](https://modrinth.com/mod/hexlands-updated/version/OgZMoAw1) |
| 26.3 | 0.170.0+26.3 | [6.4.0](https://modrinth.com/mod/hexlands-updated/version/dj9qPTCR) |
| 26.4 | 0.170.1+26.4.1 | [6.5.0](https://modrinth.com/mod/hexlands-updated/version/l72AGQ3y) |

## First launch on a dedicated server

1. In a separate server instance, install RingWorld, Fabric API and the matching
   [HexLands Updated](https://modrinth.com/mod/hexlands-updated) version.
2. Choose a circumference divisible by 2,048. The standard Small, Medium and
   Large rings all qualify. The pack cannot read or enforce this setting.
3. Choose an unused level name such as `HexRing`.
   Copy the **directory** [ringworld-hexlands](ringworld-hexlands) to
   `HexRing/datapacks/ringworld-hexlands` before first startup. Check that
   `pack.mcmeta`, `data/` and `legacy/` sit directly inside it. Extract the
   pack first if supplied as a ZIP. Minecraft uses the base pack for data
   formats 101–129 and the `legacy/` overlay for formats 101–107.
4. **Select `ringworld:hexlands` before creating the world.** Merely enabling
   the pack leaves the original world type selected. Add the pack to
   `initial-enabled-packs`, retaining any other packs you need. A minimal
   `server.properties` example for a fresh Small ring uses seed 297.

```properties
level-name=HexRing
level-type=ringworld:hexlands
initial-enabled-packs=vanilla,file/ringworld-hexlands
level-seed=297
```

Also set the Small ring dimensions and generation options in the new
instance’s `config/ringworld.properties` before first load.

```properties
circumferenceBlocks=2048
widthBlocks=128
worldLayout=VANILLA
continuousRingRiver=false
moreStructures=false
requestOceanMonument=false
wallHeightBlocks=160
wallThicknessBlocks=5
pregenerateTerrainAtlas=false
```

5. Start the server. Check the log for the chosen ring dimensions and
   `/datapack list enabled` for `file/ringworld-hexlands`. Check for a
   cobblestone border at X 0, Y 64, Z −35 on the Small 26.4 example.

**Keep the data pack and mods installed on reload.** On 26.1.2 and 26.2
this save references a registry entry supplied by the pack. Include the
world’s `datapacks/` directory in backups. Minecraft may offer a backup
when opening an experimental world in single-player. Our test opened a
copy of a server-created world. We did not test creating it from the UI.

## What to check

For a control, create a second fresh 26.4 dedicated server world using
the same settings with `level-type=hexlands:hexlands_overworld_only`.
Our runs used local RingWorld 1.6.1 development builds.

Across X 2,047 to 0 on seed 297, the terrain at Z −6 rose from Y 63
to 102 in the control. The aligned preset rose from 101 to 102.
Across the 118 interior rows, the largest difference between the two
top blocks fell from 39 blocks to 5. All 8,192 checked Atlas heights per
world matched the height above the top block on disk. A Large 26.4
ring (seed `-2162056627494116761`, 32,768 × 512) matched all 32,768
checked Atlas heights and all 46 border pairs met at Y 64. These checks
covered 32 blocks on each side of the join, a strip of the world.

As a separate check, using the aligned radius and scale with the
original Y 62–66 cap produced different brick heights at all twelve
seam crossings. For example, Z −35 dropped from 66 to 62. The fixed
cap met at Y 64 at all twelve.

The pack uses cobblestone for borders. In 26.3, a cave could leave stone
bricks suspended above an air gap. RingWorld deliberately omits detached
structures from the Atlas. At X 2,047 and Z 35 the top was Y 64, but its
Atlas height was −3. The cobblestone version retained the surface, and
all 77 affected columns matched the expected height. Andesite allowed
copper and dripstone to grow through the border in a 26.4 trial.

The Medium 26.4 check (seed `3`, 16,384 × 256) used the earlier
stone-brick prototype. Its largest step was 3 and all 16,384 checked
Atlas heights matched. All 14 structure references in that strip and
54 in the Large strip resolved to saved starts.

The combined Fabric builds repeated the Small check at seed 297 on all
four versions above. The 26.1.2 and 26.2 runs used `dfb39a92`. The 26.3
and 26.4 runs used `db655602`. After shutdown, 128 full chunks contained
32,768 matching Atlas heights. All 48 border pairs met at Y 64. No border
blocks appeared in the 3,120 partial exterior chunk records we inspected.
On 26.1.2 and 26.2 the live commands did not confirm both chunks were
loaded at that instant. The checks above use saved chunks and Atlas data.

On 26.2 a legacy density wrapper previously left a cliff at Z 4, with Y 71
on one side and Y 158 on the other. The new preset produced grass at Y 97
on both sides. All 1,260 repeated density samples agreed. The check covers
a strip around the join and makes no guarantee about other terrain mods.

A copy of the control retained its original settings and cliff after a
level-type change. On the aligned stone-brick prototype, a copied save
preserved the checked heights, biomes and Atlas colours. Reversing the
order of force-load requests kept the same top blocks at the join.
Vegetation and water away from the seam varied.

The 26.4.1 Fabric client repeated the prototype walk using the final
cobblestone preset and the 26.4 development JAR at `db655602`. At Z −34.5
the player crossed the seam in both directions. The client and integrated
server both recorded grounded movement at Y 65 in all 76 samples and no
horizontal collisions. The Atlas was still filling during this walk. The
height comparisons above use the saved Atlas.

The server's coarse preview queries the ocean floor before vegetation.
Its first and last samples on Small are at X 8 and 2,040. A tree canopy
can raise the saved surface. Use the generated terrain and the completed
Atlas to check the actual join at X 0 and 2,047. The world creation screen
uses a separate generic preview.

## Why this works

[HexLands](https://github.com/Patbox/hexlands/tree/59236c2d9a1e9bc8833f673f84912303671e75be/src/main/java/com/alcatrazescapee/hexlands)
chooses the enclosing cell before RingWorld maps the underlying noise.
Climate takes the scaled centre. Terrain noise keeps a local offset. The
generator also calculates borders independently. Wrapping a final
sample leaves the earlier choice of cell untouched.

- Two hex columns repeat every three radii along X. The usual radius of 40
  gives a period of 120, leaving eight blocks over at 2,048. A radius of
  `2048 / 51` fits 17 whole pairs in that distance.
- A biome scale of 33 preserves whole laps in the scaled coordinates.
  Keeping 32 with the new radius could send opposite representations of
  an exact tie to different neighbours at X 1,024 and Z 0.
- The ordinary brick cap uses an independent random value per axial cell.
  A constant Y 64 keeps the same cap across the join.

The 26.1.2 and 26.2 overlay uses the earlier block-state syntax and
selects `ringworld:overworld_height_first`, a multi-noise parameter list
using the vanilla Overworld preset. Generators may install their noise
graph on the first terrain query. A generator using this list receives
one ocean floor height request at X 0, Z 0 before RingWorld captures
the climate sampler. This query does not load a chunk.
Using the ordinary `minecraft:overworld` list leaves the original
initialization order in place. The opt-in also lets older density wrappers
expose their child samplers during 26.2’s noise traversal. HexLands 6.3.0
itself decides whether neighbouring biomes warrant a border. We checked
this on seed 297. Other seeds may produce different borders.

Run `python -B -m unittest scripts.test_hexlands_preset` from the checkout
to check the preset files and sampled grid positions.

## HexLands seam checks

The optional cobblestone preset was checked on three saved Fabric worlds.
For each one, the survey reads the last 32 columns of the circumference
and the first 32 across the seam. It excludes the wall strip when searching
for a route. Each step needs a solid floor, two clear blocks and no more
than one block of height change from the previous step.

| Size | Seed | Atlas heights equal to surface plus one | Matching border pairs at Y 64 | Columns on a route |
| --- | ---: | ---: | ---: | ---: |
| 2,048 × 128 | 297 | 8,192 | 12 | 79 |
| 2,048 × 256 | 871 | 16,384 | 24 | 82 |
| 32,768 × 512 | −2162056627494116761 | 32,768 | 46 | 69 |

The saves contained vegetation on each side and roofed openings crossing
the seam underground. A route through this sample establishes local
clearance only. Survival conditions depend on the seed and biome.

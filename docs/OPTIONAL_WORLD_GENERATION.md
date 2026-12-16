# Optional world generation

The new-world generation panel exposes Continuous ring river and More structures,
both Off by default. These choices are saved with the world and shared by both
loaders. Archipelago remains implemented but is hidden for this release.

## Atlas detail

The server captures one sample per block for every world. World creation shows
the source size but offers no quality selector. The 16,777,216-cell limit applies
to this fixed source; reduce Around or Across if the ring exceeds it.

Each player independently selects Low, Medium or High on the RingWorld Map or
with `/ringworld lod`. Medium is the default and reset target. Changing detail
does not alter generation settings or regenerate the server Atlas.

| Client detail | Display sample step | Maximum texture | Height-mesh step |
| --- | ---: | ---: | ---: |
| Low | 8 blocks | 4,096×1,024 | 8 blocks |
| Medium | 2 blocks | 16,384×1,024 | 4 blocks |
| High | 1 block | 32,768×2,048 | 1 block |

Hardware texture limits still apply. Legacy serialized fidelity IDs are retained
as metadata; they no longer select production sampling or client quality.

## Historical fidelity benchmark

The following measurements describe the former selectable server profiles,
not the current fixed one-block source.

A repeatable local benchmark for the default 16,384×256 ring measured these
deterministic source sizes on 2026-08-31. Timings are a single development-Mac
sample and are informative rather than release performance evidence.

| Profile | Cells | Raw Atlas | Gzip | Save | Load | CPU texture/mips |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Performance | 16,384 | 128 KiB | 62 KiB | 87 ms | 85 ms | 69 ms |
| Balanced | 65,536 | 512 KiB | 240 KiB | 352 ms | 208 ms | 109 ms |
| High | 262,144 | 2 MiB | 975 KiB | 1.02 s | 594 ms | 160 ms |
| Very high | 1,048,576 | 8 MiB | 3.77 MiB | 3.31 s | 1.84 s | 284 ms |

Reproduce it with `./gradlew runAtlasFidelityBenchmark`; the full report is
written to `build/reports/ringworld/atlas-fidelity.md`.

## Archipelago

`RingMacroTerrain` builds seed-derived island anchors in periodic X cells. It
uses nearest periodic distances, width-scaled elliptical islands, layered edge
noise and a guaranteed seam-adjacent anchor. The macro field modifies the
continent and near-surface density signals; normal Minecraft surface rules,
caves, aquifers, features, structures and blocks still build the final world.
Its vertical influence is deliberately limited to the surface band so it
cannot turn an island column solid to build height.

## Generation versions

These settings remain optional in new Overworlds. A saved generation format of 1 keeps
the harmonic river, forced river biomes and original extra-placement grid, even in
unexplored chunks. Turning either setting on during creation selects generation format
2. Turning both off retains the original default identity. The existing settings
codec, network field and Atlas fingerprint carry that generation version. Hosts and
clients need builds that understand the new opt-in format.

## Continuous river

The route follows the same seeded, periodic climate samples that select Minecraft
biomes. Every 16 blocks around the ring the planner considers rows 8 blocks apart. It
favours near-zero weirdness and lower terrain at sea level. A moving seeded preference
breaks up long straight reaches. A path can move one row between samples and must
reconnect across the seam. Cubic interpolation smooths position and width through the
join.

Vanilla rivers can branch or end, so the mod still connects the loop. It leaves biome
selection to Minecraft. A mountain keeps its native surface and a water-level bore
passes underneath. At the centre the cut extends six blocks below sea level.
Two scales of periodic rock noise vary the arch between five and ten blocks
above sea level. The opening tapers towards the banks. Dry aquifers receive water before
features run. The world-generation region also limits selected natural obstructions in
the centre lane, including dripstone coming from adjacent chunks.

The route is calculated once at noise setup. It requires no neighbouring chunk reads.
It changes no live block placements or player builds. The stronghold fixture checks
three wet, collision-free positions across the river and three blocks of clearance
above each. Add `-PringTestRiverLap=true` to that fixture on an opt-in disposable ring
to sample every X instead of eight sections.

## More structures

The extra random-spread grid now fits inside the finite width. Fractional budgets on
small rings use a deterministic draw. Rates are extra attempts per vanilla
spacing-square of usable land, before eligibility checks.

| Extra attempts | Families |
| --- | --- |
| 0.85 | Villages, desert pyramids, igloos, jungle temples, swamp huts, trail ruins and ruined portals |
| 0.55 | Outposts, ancient cities, trial chambers, shipwrecks and ocean ruins |
| 0.30 | Woodland mansions |

All other placements retain their existing policies, including guaranteed strongholds,
requested monuments and third-party sets. Candidate cells use the inverse of the
position-to-cell mapping. Padding separates neighbours. A final check rejects
proximity to a vanilla candidate of that placement across either side of the seam.
Vanilla frequency, biome, terrain and exclusion checks still apply. For a bonus
start with one identifiable placement, RingWorld checks the assembled bounding
box before storing the start and rejects pieces reaching into either wall. This
leaves vanilla starts and ambiguous placements alone. Very large vanilla
structures can already extend past the finite band.

### Small-ring comparison

Six Fabric 26.4 development worlds used 2,048 × 128 blocks and a continuous
river. Each pair kept the same seed and differed only in More structures.
The survey visited 1,024 chunks. Times exclude startup and shutdown. Sizes
cover the Overworld region files after the server stopped.

| Seed | Starts off → on | Added landmarks | Seconds off → on | MiB off → on |
| --- | --- | --- | --- | --- |
| 3 | 4 → 6 | Shipwreck, ruined portal | 23.16 → 23.06 | 24.33 → 24.37 |
| 42 | 7 → 10 | Shipwreck, ruined portal, cold ocean ruin | 21.77 → 21.78 | 23.05 → 23.05 |
| 297 | 6 → 6 | None | 26.68 → 27.81 | 24.41 → 24.41 |

All 17 original starts retained their family and chunk coordinates. All five
new footprints were in bounds. Saved blocks included chests in both wrecks,
obsidian at both portals and suspicious gravel in the ruin. All in-band
references resolved. On 297 the existing ancient city and trial chamber had
overlapping piece bounds in both settings. The revised arch was then
checked with More structures enabled on all three seeds. Start inventories
and reference counts matched the previous runs. Independent reads of each
saved channel found water and three clear blocks at 6,144 of 6,144 positions,
including both sides of the seam. The older generator on 297 cleared only
1,346 positions. Density and cost on larger dimensions remain to be tested.

### Boat passage on seed 297

The new channel also prevents a magma patch directly below the six-block
water column from starting a downward bubble column. This affects the bed
at sea level minus seven within 2.5 blocks of the planned centreline. On
seed 297 there were 40 magma blocks directly below the three checked lanes
before this change and zero afterwards. One level deeper, the same 50 magma
blocks remained. All 6,144 saved positions still passed clearance checks.

A Fabric 26.4 dedicated server reopened a copy of that 2,048 × 128 save.
A real client mounted an oak boat at X 1,568.5. The driver held forward
and steered by setting yaw from the planned centreline. Minecraft handled
propulsion, buoyancy and collision. Neither position nor velocity was set by
the driver during the lap. The server recorded 2,048.137 blocks of forward
X travel, one wrap, continuous occupancy and a finish at canonical X 1,568.637
after 5,206 ticks (260.29 seconds). The client received no player position
corrections after departure. This is a guided lap on one seed. Some stretches
are dark, and the distant surface is visible through tunnel openings at the
five-chunk test distance.

## Repeatable validation

The guaranteed-structure fixture accepts these options on both loaders:

```sh
./gradlew :runStrongholdTestServer \
  -PringStrongholdTestCircumference=2048 \
  -PringStrongholdTestWidth=128 \
  -PringWorldLayout=ARCHIPELAGO \
  -PringContinuousRiver=true \
  -PringMoreStructures=true \
  -PringAtlasFidelity=VERY_HIGH

./gradlew :neoforge:runStrongholdTestServer <same properties>
```

For a full-lap passage check on a new ring, add `-PringTestRiverLap=true`
to the command with `-PringContinuousRiver=true`. The usual check covers eight
sections. The fixture also verifies periodic heights, finite rims, saved policy,
the stronghold and portal room, and normal shutdown.

## Historical generation format 1

On 2026-08-31 the original eight-section river biome and channel check passed
Fabric and NeoForge on Minecraft 26.1.2 and 26.2. That version kept the channel
open to the sky at every elevation. Its eight sample sites could miss both dry
reaches and obstructions between samples.

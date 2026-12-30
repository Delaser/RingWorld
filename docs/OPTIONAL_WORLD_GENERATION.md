# Optional world generation

The new-world generation panel exposes Continuous ring river and More structures,
both Off by default. These choices are saved with the world and shared by both
loaders. Archipelago remains implemented but is hidden for this release.

## Atlas detail

The server captures one sample per block for every world. World creation shows
the source size but offers no quality selector. The 16,777,216-cell limit applies
to this fixed source; reduce Around or Across if the ring exceeds it.

Each player independently selects Low, Medium, High or Ultra on the RingWorld Map or
with `/ringworld lod`. Medium is the default and reset target. Changing detail
does not alter generation settings or regenerate the server Atlas.

| Client detail | Display sample step | Maximum texture | Height-mesh step |
| --- | ---: | ---: | ---: |
| Low | 8 blocks | 4,096×1,024 | 8 blocks |
| Medium | 2 blocks | 16,384×1,024 | 4 blocks |
| High | 1 block | 32,768×2,048 | 1 block |
| [Ultra](ULTRA_ATLAS.md) | 1 block | 32,768×2,048 | High plus local voxel strips |

Hardware texture limits can make several blocks share a texel. On a completed
one-block Atlas, High keeps the terrain height at the texel centre and averages
the tinted colours across its footprint. It combines the brightest block light
with the mean light, so an isolated lamp near the edge stays visible. The same
filter applies to subsequent edits. Incomplete previews keep their existing
coverage rules. Legacy serialized fidelity IDs remain metadata only.

For a full rebuild of a complete Atlas, the client shades each texture row
once the heights on both sides are available. At 32,768 × 512 this requires
384 KiB of temporary heights instead of 64 MiB. The output texture, mesh and
server Atlas keep their existing dimensions. Progressive builds still use the
full height field to fill gaps.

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
Three scales of periodic rock noise vary the arch between five and ten blocks
above sea level. The opening tapers towards the banks. Dry aquifers receive water before
features run. The world-generation region also limits selected natural obstructions in
the centre lane, including dripstone coming from adjacent chunks.

Periodic noise shapes the two ice margins separately and varies the tunnel
shoulders. Before decoration, shallow grass and soil caps up to three blocks thick
above a cut are cleared. Rock bridges and thicker hills remain. At water level
the five-block passage stays open through village path planks, dirt paths and
icebergs. Wrecks and surface ruined portals that cross the lane move as
whole templates towards the nearest clear bank before their bounds are
recorded. The search stays inside the rims and within 32 blocks of the
original site. If neither bank fits, the template stays in place. The
full-lap check can flag such obstructions.

While assembling a village, the generator reserves the navigable channel
in the collision check for new pieces from Minecraft village pools. The
vanilla planner can then try another piece. This leaves an existing village
or a high road over a tunnel alone. The narrow lane also filters scattered
portal debris, solid coral, sea pickles and mossy cobblestone.

The route is calculated once at noise setup. It requires no neighbouring chunk reads.
It changes no live block placements or player builds. The stronghold fixture checks
five positions across the river with two blocks of water free of collisions and
bubble columns, and four blocks of clearance above each. The lap check visits
up to 64 consecutive positions along X per server tick. Use
`-PringTestRiverLap=true` on an opt-in disposable ring to sample every X
instead of eight sections.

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
1,346 positions. The Medium comparison follows below.

### Medium ring, seed 297

Two fresh Fabric 26.4 worlds used 16,384 × 256 blocks with the river enabled.
The server requested eight concurrent chunks for both runs. The timer measures
Atlas job time after spawn. Region bytes cover Overworld terrain files on disk.
The Fabric development JARs were `986ea81399a0166a279d91152f25dcb65ff35d34c267ac1a48ecf233b1d39070`
(On) and `413052892447355ec3509e6e7b0b3a71edc35bccd8cedcd59f7a7f60fe38c050`
(Off). Between these builds only the test fixtures changed.

| More structures | Starts | References | Atlas seconds | Region bytes |
| --- | ---: | ---: | ---: | ---: |
| Off | 120 | 6,807 | 237.35 | 265,400,320 |
| On | 134 | 7,033 | 232.65 | 265,592,832 |

Both worlds saved 16,384 complete in-band chunks and 4,194,304 samples.
The additional starts were five ruined portals, four wrecks, three ocean
ruins, a plains village and trial chambers. All 120 original starts retained
their family and chunk. Every bonus start had saved loot metadata and stayed
inside the rims. No additional piece box intersected another start's pieces,
including neighbouring periodic images. The 50 original starts whose boxes
reached the five-block rim margin were the same with either setting. All
references resolved, including 44 distinct exterior targets in each world.
This checks saved bounds and references. It does not certify every vanilla
structure block at a wall. The 188 KiB increase and similar times are one pair.

The initial development save had 181 blocked positions in the five-block lane.
The new saves both had 81,920 clear positions with two wet blocks, four air
blocks and no magma directly under the six-block channel. At X 9,736–9,763
the extra wreck moved from Z 11–19 to 2–10. Its three chests retained treasure,
supply and map loot tables. The random loot seeds changed on regeneration.
On a 300-block frozen reach beginning at X 14,600, a five-block opening
occurred in 225 columns before and six after the ice-margin change.

### Boat passage on seed 297

The first bed guard covered sea level minus seven within 2.5 blocks of
the planned centreline. On the Small ring there were 40 magma blocks
directly below the three checked lanes before this change and zero afterwards.
One level deeper, the same 50 magma blocks remained. All 6,144 saved
positions still passed clearance checks.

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

### Medium lap and weather follow-up

A Fabric 26.4 client repeated the guided run on the fully generated Medium
save with More structures enabled. Both clocks targeted 60 ticks per second
for the test. The player stayed in the boat from X 16,000.5 to 16,000.565,
travelling 16,384.065 blocks along X with one wrap in 42,782 server ticks
(713.05 seconds). Neither the player nor the vehicle received a position
correction after departure. This measures passage at an accelerated tick
rate. The Small lap above used normal speed.

The initial driver aborted on a large displacement between server ticks.
The second driver checked each accepted vehicle move as well as the total
per tick. Three tick totals exceeded 1.5 blocks. The server processed as
many as five moves together, with a maximum individual step of 0.4 blocks
across 42,780 moves. The first attempt did not log individual packets.

After the lap, the stopped save contained 31 new ice blocks in the five-block
passage, seven downward bubble columns and one extra water block over the
usual surface. The seven sources were at Y 43, 54 and 55. The new guard
checks deeper magma writes at generation time in the already resolved chunk.
It replaces magma with stone if the column above consists of water sources
or bubble columns through the planned bed. Solid cover stops the check.
The weather guard vetoes natural freezing at sea level minus one only within
2.5 blocks of the route on a format 2 river Overworld. Placement by players
is unaffected. Neither change removes existing ice or magma from a save.

Both Fabric and NeoForge 26.4 passed the follow-up on fresh seed 297
Medium worlds. Each checked all 16,384 longitudes. The unfiltered biome
test found 294 positions eligible to freeze, and the weather path returned
false at all of them. The saved files had 81,920 clear positions per loader.
The seven exposed magma sources in each control became stone. All 101
covered Y55 samples on Fabric matched. NeoForge had 103 before and 101
after, with two differences under dripstone. This was a fresh generation
and weather check. The boat lap preceded the weather and village changes.

The original Medium copies passed the river checks but had the monument
request disabled. Their separate guaranteed monument assertion failed.
On fresh worlds with the request enabled, both loaders passed the original
monument, stronghold, portal room, periodic height and rim checks. The final
test servers used buffered chunk writes and normal shutdown. The river
inspection read the saved region files after the processes exited.

### Large channel and structure check

The Fabric 26.4 Large check used seed 297, 32,768 × 512 blocks, the river,
extra structures and a requested monument. The first run encountered a
snowy village lamp post at X 3,358, Y 63, Z 79. After reserving the lane
during village layout, the same start saved 199 pieces including 19 houses.
The survey now reports up to twelve problem locations and counts every
failure before failing the fixture. The next run found 110 failed checks,
including ruined portal material, coral and a mossy boulder.

After the final adjustments, all 32,768 sections passed. The portal near
X 23,208 moved ten blocks across the width, with its chest at Y 63, Z 55
and its ruined portal loot table intact. There were 7,884 river biome
samples and 1,545 weather freeze candidates. The saved files contained
water across the 163,840 checked positions and no exposed magma in the
lane. Nine positions had noncolliding vines overhead. This was a route
survey. It did not generate the entire Large Atlas or drive a boat on Large.

### Final river checks

All eight Fabric and NeoForge development builds passed their automated
tests. The following six separate Fabric and NeoForge dedicated servers
ran the full-length river check and saved normally. Each row represents
a fresh world with both optional generation settings enabled.

| Minecraft | Loader | Seed | Ring | Positions checked | Vanilla freeze candidates prevented |
| --- | --- | ---: | --- | ---: | ---: |
| 26.1 | Fabric | 3 | 2,048 × 128 | 10,240 | 0 |
| 26.2 | Fabric | 3 | 2,048 × 128 | 10,240 | 0 |
| 26.3 | Fabric | 3 | 2,048 × 128 | 10,240 | 0 |
| 26.4 | Fabric | 297 | 16,384 × 256 | 81,920 | 294 |
| 26.4 | NeoForge | 297 | 16,384 × 256 | 81,920 | 294 |
| 26.4 | Fabric | 297 | 32,768 × 512 | 163,840 | 1,545 |

Both final Medium saves had 103 buried magma positions at Y 55 and
none exposed in the lane. The three shipwreck loot tables remained.
These counts reflect the final structure placement code. The earlier
before-and-after weather comparison used the preceding village layout.
The initial generation and shutdown checks used synchronous region
writes. The final surveys used buffered writes and normal saves.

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

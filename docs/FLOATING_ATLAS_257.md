# Floating builds and the distant Atlas (#257)

## Selected implementation

This implements the lighter omission alternative from [#257](https://github.com/Delaser/RingWorld/issues/257).
Recognized detached building layers are omitted from the distant terrain summary;
the usual sampler captures the ground beneath them. Real blocks remain in the
world, with normal nearby rendering, collisions, editing and saves. The building
has no distant replacement after real chunks fade out. This deliberately avoids
the extra prism geometry and layered transport of the discarded volume prototype.
The unrelated experimental branch was not merged.

`RingAtlasColumnSurface` selects a block Y from the current chunk's
`WORLD_SURFACE` column. It skips a layer only when its top and bottom are
recognized manufactured materials, the contiguous layer is at most 64 blocks
thick, an actual air gap of at least eight blocks lies beneath it, and another
non-air block exists below the gap. It repeats for stacked detached layers and
stops at the first retained surface. Reads never go below the dimension minimum;
an ordinary natural column needs only one classification. It never loads a
neighbour chunk or scans the world for structural connectivity.

`RingAtlasSurfaceSampler` recognizes planks, wool, stone-brick blocks, slabs,
stairs and walls via Minecraft tags, plus an explicit vanilla list for concrete,
glass, quartz, storage containers, metal/gem storage blocks, sea lanterns and selected polished
stone/deepslate masonry. Natural stone, dirt, logs, foliage, fluids, ores and
unrecognized materials are retained. An explicitly manufactured tag can opt a
modded block into the rule; registry-name matching applies only to vanilla IDs.

The selector is used in **both** initial chunk capture and the existing dirty-cell
recapture in `RingAtlasPregenerationService`. Normal surface/side colours,
foliage and water tint, texture luminance, water coverage and exposed block light
are sampled at the selected underlying surface. No client-side column scan or
transient replacement snapshot is introduced. The server remains the only writer;
live edits use the existing bounded recapture queue and ordered tile/revision
stream on Fabric and NeoForge. Support changes beneath a manufactured top also
invalidate its column even when they lie below the stored top face. The edit hook
checks only that top material; the full column scan remains queued. This prevents
support removal from leaving a previously ground-connected cliff in the Atlas.

## Cache and version scope

Disk Atlas format is now **11**. The format-derived world hash changes too, so
old top-only samples cannot silently retain false cliffs. Both client and server
reject old caches and rebuild from canonical chunks. A progressive placeholder
is visible while missing samples are captured; generation remains resumable.
Real world blocks and saved world settings are unchanged. This is not a full
world regeneration and does not force disabled background pregeneration on.

The twelve-byte cell representation, v4 metadata/tile channels, block-light/water
nibble packing and existing revision protocol are unchanged. Python recovery
readers and their independently checked Java hash goldens now use format 11.
The change is shared across 26.1–26.1.2, 26.2 and 26.3, on both loaders.

## Intentional limits

This is a conservative column heuristic, not a general floating-object renderer.
Small gaps, layers thicker than 64 blocks, columns extending to the ground, and
builds made from natural or unknown materials remain in the heightfield. A layer
with natural material at its top or underside is retained. Mixed or vegetated
builds can therefore be only partly omitted. A roof supported by pillars in
other columns can be omitted between the pillars; connectivity is not inferred.
A structure over empty void is retained if there is no underlying sample.
Outside the ring's finite Z band there is still no terrain Atlas coverage.

No setting or slash command is added for this sampling policy. Nearby block
normalisation (#256), wall closure/depth, altitude-aware coverage and cloud
behaviour remain separate and unchanged. Nether and End are unaffected.

## Development validation

The pure selector tests cover stacked layers, protected natural/unknown surfaces,
solid supports, small gaps, exact eight-block/64-block boundaries, thick layers,
empty columns and bounded reads. Existing Atlas storage, tile, LOD, material,
revision and lifecycle contracts run with the new cache identity.

The opt-in `ringworld.captureFloatingAtlas` native fixture uses a disposable copy
of `RingWorld Floating Structure Study (1)`, named
`RingWorld Floating Atlas Review`. It rebuilds the old cache, captures a baseline,
places stacked quartz/gold platforms, and checks grass, water and foliage samples
including both sides of the canonical seam. Natural stone/log, polished deepslate,
short-gap and thick-layer controls exercise actual Minecraft material classification.
It checks that actual blocks remain,
then adds/removes a vertical support and observes authoritative and client Atlas
changes. It separately recaptures a loaded chunk, saves/disconnects, checks raw
client teardown, and reopens the same world with filtered data and real blocks.
Five captures show the baseline, nearby blocks and Low/Medium/High distant views.
Settled capture windows record real frame counts, mean/max duration and frames
above 50 ms at a 60 FPS cap; these observations are not an uncapped benchmark.
The runner mutes the disposable client and uses a hidden window.

Evidence is retained under ignored `logs/floating-atlas-257/`. These are focused
source-development checks, not frozen-candidate release qualification. The owner accepted the screenshot gallery and requested merge on 9 October
2026. Dedicated-server lifecycle checks and the full frozen release suite remain
required before publication; separate owner motion review is not recorded. All six source build/test cells pass: 467 Java cases per loader on 26.1.2/26.2
and 470 per loader on 26.3, with zero failures/errors/skips. The 355 static checks
pass. All six focused native integration checks pass, with 30 unaltered captures.

| Minecraft | Loader | Java cases | Native sampling / live support / save-reopen | Captures |
| --- | --- | ---: | --- | ---: |
| 26.1.2 | Fabric | 467 | PASS | 5 |
| 26.1.2 | NeoForge | 467 | PASS | 5 |
| 26.2 | Fabric | 467 | PASS | 5 |
| 26.2 | NeoForge | 467 | PASS | 5 |
| 26.3 | Fabric | 470 | PASS | 5 |
| 26.3 | NeoForge | 470 | PASS on unchanged retry | 5 |

The local gallery is `logs/floating-atlas-257/index.html`, accompanied by
`native-results.json`, six `native-<version>-<loader>.log` files and
`frame-observations.json`. This ignored evidence is not a distributable website
asset. Fixture source and this result record are committed.

The first fixture run exposed incomplete floor setup in unloaded test chunks;
forcing/loading the disposable chunks repaired that setup. The next run exposed
an actual live-invalidation bug: removing support below a cached high face did
not queue a resample. The manufactured-top invalidation exception fixes it and
all final cells verify the support insertion/removal cycle. Both failed logs
are retained. The first 26.3 NeoForge run completed every fixture assertion but
logged two Netty `ClosedChannelException` errors during normal disconnect; it
failed the strict log gate. An unchanged-code retry passed the complete fixture
and strict gate. Its failed log remains as `native-26.3-neoforge-disconnect-error.log`;
the successful retry does not erase the transient disconnect concern.

26.2 Fabric's development profile-key authentication failures are recorded
separately; the runner permits only that known unauthenticated-development
condition, not arbitrary runtime errors. All successful runtimes exited normally.

Frame observations contain occasional slow frames across the capped 4K windows.
There is no matched pre-change benchmark, so these results do not establish
unchanged performance or absence of stutter. Dedicated-server lifecycle testing,
full frozen release qualification remain outstanding before publication. The
owner accepted the screenshot appearance and authorized merge on 9 October
2026; separate motion review is not recorded. The large server preparation uses published 1.3 and therefore does
not qualify this branch.

To reproduce, enable `-Dringworld.captureFloatingAtlas=true` on `:runClient` or
`:neoforge:runClient` with a disposable copy of the documented source world.
The fixture's `RingWorld Floating Atlas Review` save is mutated intentionally;
never point it at a valued world. Use the corresponding supported-version
Gradle pins and `-Dringworld.backgroundTestWindow=true` for a hidden, muted run.

## Long side faces close to the camera

A material outside the omission rule can leave a tall Atlas side between
the canopy and the top of a build. A player looking across it may have both
the ground and the top outside the vertical draw range. Interpolating two
absolute distances then draws a column through the player's line of sight.

The surface shader now interpolates signed height first, then computes the
distance to the camera's height for each fragment. Nearby air stays clear.
The same horizontal and vertical limits still allow distant terrain above
and below the live range. This changes rendering only. It leaves block
selection, collision and the saved Atlas unchanged.

On a copy of the 26.4 upgrade test world, four barrels at Y 288 over a
forest caused a pillar at a three-chunk view distance. The camera was
at (0.5, 128, 0), facing yaw −67°. From the identical position, the
corrected view showed clear sky in the affected area by day and stars
by night. A separate 16-chunk view checked the actual sea lanterns
on the nearby industrial wall.

## Detached storage above the terrain

A single surface height cannot describe a barrel floating far above water.
At Y288 above water ending at Y62, the old Atlas joined Y289 to Y63.
The temporary terrain shown during arrival exposed that 226-block side
even inside the normal live view. Changing sky colour did not cause it.

Dry vanilla barrels, chests (including trapped and ender chests) and
shulker boxes now follow the manufactured-layer rule. A layer needs a
real surface below it, at least eight air blocks and at most 64 blocks
of thickness. A continuous support beneath the column keeps the top.
Fluid states retain priority, and names in other namespaces do not opt in.
The sampler reads block states only. Real blocks and inventories are untouched.

This affects initial capture, chunk-load refresh and queued edits. Existing
Atlas files keep their format and refresh as their actual chunks are sampled.
An old distant sample can remain until then. No neighbour loads, global
regeneration or changes to water, terrain coverage or sky shaders are needed.

### Barrel control on three branches

The December 2026 development check put four barrels at X4 through X7,
Y288, Z4 on copies of 2,048 × 128 rings. The first held seven diamonds.
The Atlas kept the original heights under all four barrels. Adding a
stone column from Y120 through Y287 below the first barrel raised only
its cell to 289. Removing the stone restored the original heights while
the seven diamonds were still in place.

| Native client | Original heights | With the stone column |
| --- | --- | --- |
| 26.4.1 Fabric | 63, 63, 63, 63 | 289, 63, 63, 63 |
| 1.21.1 NeoForge | 103, 102, 102, 102 | 289, 102, 102, 102 |
| 1.20.1 Forge | 103, 102, 102, 102 | 289, 102, 102, 102 |

After removing the test blocks and saving, each Atlas still held all
262,144 cells with the original heights at those coordinates. In the
26.4.1 water scene, none of the 12 arrival frames with barrels or 12
without showed the old vertical stripe. The sky comparison applies
only to that camera and scene. The two ports used higher ground.

# Choosing the default Atlas detail

Keep **Medium** when a client starts, resets or leaves a session. Keep Low,
Medium, High and Ultra available on the Map and through `/ringworld lod`.

- High showed finer detail on the Small ring's grassy cliff at eight chunks.
  Both settings showed the village lights and the bridge. At 24 chunks, the
  contrast was clearest on distant rock and snow and the treetops at the
  far end of the short, wide ring.
- The Medium ring used the same 16,384 × 256 texture on both settings.
  High still needed 15.81 million vertices versus 2.44 million. At 24 chunks,
  the first complete view appeared 5.84 seconds after playable terrain on
  High and 2.79 seconds after it on Medium.
- The same interval on Large was 8.51 seconds on High and 6.31 seconds on
  Medium. Some startup and movement timings favoured High. They do not
  provide a reliable threshold for automatically switching settings.

Texture support alone cannot predict what it will cost to prepare the
terrain. See the [device limit comparisons](ATLAS_CAPS_349.md) for controlled
tests with smaller textures and the separate worker memory improvements.

## Large High failure

The original 26.4.1 NeoForge client received all 16,777,216 Large Atlas
samples within 5.0 seconds. Its renderer then failed 20 times in one session
before a normal window close. Minecraft rejected the single triangle stream
at its 16,777,215 vertex limit. The limit counts **vertices**, independent
of the number of source samples. Repeated attempts could never fit that mesh.

The batch repair starts a fresh vanilla builder after 32 complete GPU
pages. That bounds each builder at 4,718,592 vertices. Every page retains
its original order, indices, bounds and content hash. A partly refreshed
surface still skips only retained pages. All four 26.x renderer adapters
use the same packing implementation and retain their own triangle topology.
The saved Atlas, requested detail and draw distances are unchanged.

The repaired High client packed all **17,268,144 vertices** on the first join
and after disconnecting and reopening the same copy. No packing exception
recurred. On Medium the patched and original clients produced identical
daylight and night images looking straight up. More than 99.78% of seam
pixels matched exactly. Animals can move during these captures.

## Native measurements

The Large pair used the batch repair. Other pairs used the baseline.
Paired values read **Medium / High**. Each pair used the same saved input
and camera route. These are individual observations. Times start at the
request to open the save. Compare the lag between playable terrain and
the complete Atlas to reduce the effect of variable server startup times.

With the heap reduced to 1,536 MiB on Small at eight chunks, the first Atlas
appeared 0.68 / 1.92 seconds after playable terrain. Both clients completed
without a full garbage collection. This test constrains Java memory only.
It does not measure a second physical GPU or processor.

| Ring, loader | Chunks | Heap limit MiB | Playable s | Atlas s | Settled s | Peak heap MiB | Peak dedicated MiB |
|---|---:|---:|---:|---:|---:|---:|---:|
| Small, Fabric | 24 | 3,400 | 5.08 / 3.35 | 5.92 / 4.87 | 10.97 / 7.97 | 1876 / 1888 | 407 / 407 |
| Small, Fabric | 8 | 3,400 | 3.64 / 3.62 | 4.32 / 5.64 | 4.76 / 5.64 | 680 / 937 | 407 / 407 |
| Small, Fabric | 8 | 1,536 | 3.60 / 3.44 | 4.28 / 5.36 | 4.69 / 5.36 | 670 / 686 | 407 / 407 |
| Medium, NeoForge | 24 | 3,400 | 5.21 / 5.27 | 8.00 / 11.11 | 11.41 / 11.70 | 1425 / 1396 | 621 / 621 |
| Large, NeoForge | 24 | 4,096 | 5.02 / 5.01 | 11.34 / 13.51 | 20.48 / 21.54 | 2982 / 2676 | 841 / 927 |
| Short and wide, Fabric | 24 | 3,400 | 3.66 / 3.62 | 5.04 / 5.65 | 17.48 / 16.65 | 1635 / 1762 | 471 / 471 |

## Travel and live changes

These are frame intervals in milliseconds at the 95th percentile and maximum.
A frame interval includes the work of the entire game. The travel window starts
immediately after a screenshot and includes a short hold before movement.
The edit window includes both the changes and time for Atlas updates.

| Ring, loader | Chunks | Heap limit MiB | Travel P95 | Travel max | Edits P95 | Edits max |
|---|---:|---:|---:|---:|---:|---:|
| Small, Fabric | 24 | 3,400 | 9.11 / 9.29 | 22.06 / 23.21 | 8.97 / 8.92 | 32.88 / 32.01 |
| Small, Fabric | 8 | 3,400 | 9.00 / 8.97 | 27.73 / 27.59 | 8.95 / 8.90 | 12.98 / 27.47 |
| Small, Fabric | 8 | 1,536 | 8.96 / 8.93 | 22.00 / 16.23 | 8.99 / 8.94 | 14.10 / 18.71 |
| Medium, NeoForge | 24 | 3,400 | 10.65 / 12.20 | 37.00 / 36.34 | 8.91 / 9.01 | 39.24 / 28.20 |
| Large, NeoForge | 24 | 4,096 | 16.96 / 17.18 | 43.36 / 38.69 | 9.00 / 8.98 | 31.42 / 57.45 |
| Short and wide, Fabric | 24 | 3,400 | 12.55 / 13.38 | 34.12 / 37.77 | 9.00 / 8.97 | 42.66 / 29.86 |

The platform floated above the land. The [floating-build policy](FLOATING_ATLAS_257.md)
keeps the ground visible beneath it. The edit windows above measure server
changes, lighting and Atlas revision work. They do not guarantee that each
edit triggered a full mesh rebuild. The lit village comparison used the
existing grounded build in the saved Small world.

### A visible edit across the ring

A second Fabric test on Small at 24 chunks, with a 3,400 MiB heap, wrote
the same pattern directly into the surface. Both settings showed the orange
light on the opposite side at night. After shutdown, all 49 targeted
terrain cells in each saved Atlas had changed and carried block light 15.
The world files contained all 49 sea lanterns at the expected heights.

As a visibility check, the central 16 × 16 pixels contained 61 / 54 pixels
with a red channel above 127. The detached platform controls had zero on
both settings at the same camera pose. The edit window's 95th percentile
was 8.98 / 8.95 ms, with a maximum of 13.94 / 27.80 ms. A preliminary
probe that queried the height before loading the target chunks was
excluded. The accepted test loaded both chunks and checked each write.

## Disconnect and return

Returning to the title screen restored Medium, including after a High run. The
probe then selected the original comparison detail and reopened the edited
copy in the same game process.

| Ring, loader | Playable s | Atlas s | Settled s |
|---|---:|---:|---:|
| Small, Fabric | 2.07 / 1.69 | 2.30 / 2.14 | 4.50 / 4.39 |
| Large, NeoForge | 3.29 / 2.95 | 6.84 / 7.58 | 9.64 / 9.25 |

## Test conditions

Only the local detail setting varied within a pair. The server and world
generation settings matched. No original save or release artifact changed.

The native checks used 26.4.1 on Windows. The 15 successful runs include
seven matched pairs across Fabric and NeoForge and one original Medium
control on Large. The 80 captures include five returns. The game used a
1,280 × 720 hidden window, VSync off, a 120 FPS cap, five available processors
and six simulation chunks. The client and integrated server shared each heap.
The QA mod attached to Minecraft ticks and rendered frames. It selected detail
before opening the world, checked it again while joining, hid the HUD and
required a zero master volume. Runs used independent disposable copies and
compared the source inventory before and after each test.

All four inputs used seed 297 with complete, one-block format 11 Atlases.

| Saved input | Dimensions in blocks | Cells |
|---|---:|---:|
| Small with lit village | 2,048 × 128 | 262,144 |
| Medium | 16,384 × 256 | 4,194,304 |
| Large | 32,768 × 512 | 16,777,216 |
| Short and wide | 2,048 × 416 | 851,968 |

Each run used a fresh game directory and started timing at the request to open
the save. OS file caches and driver caches could remain warm. All times include
ordinary integrated-server work. Clients opened copies of saves created
with 26.4 for the presets and a newly pregenerated 26.4.1 custom world.

- **Playable** is the first tick with no loading screen, a local player and a
  client chunk at the player's position.
- **Atlas** requires the renderer's complete, terrain-height surface for the
  active world. Streaming terrain can still be settling at that point.
- **Settled** also requires the intended seam viewpoint, a loaded chunk near
  the west edge of the requested view and all requested sections rendered.
- **Heap** is the largest observed JVM used-heap sample at a frame or
  world open. **Dedicated** is peak dedicated usage reported by Windows GPU
  Process Memory for the game PID, sampled about three times a second. Both
  include the whole game. Neither isolates allocations made by the Atlas alone.

The camera looked west from (12.5, 132, 0.5). The travel stress test moved a
spectator through the seam in 81 scripted 1.25-block steps. It used server
position changes and measures streaming under motion. It cannot establish
ordinary player movement correctness. After returning to the start, the
camera faced the opposite side. Five edits alternated sea lanterns and gold
on a seven-by-seven platform centred at (half the circumference + 12, 142, 0)
without changing the original world. The second viewpoint at (864.5, 103,
12.5) faced west and up at −69° for the daylight and midnight comparisons.
The Small input includes a village at that bearing.

The 26.x source sets share the client selection, display sampling and mesh
profile code. GPU adapters and frame timings can differ. These observations
apply to the tested hardware and software. A single observed maximum does
not establish a hardware requirement or a statistically significant ranking.

### Source and hardware

The baseline code was `630662ed`. Its source matched `5b625452`. The repaired
Large comparison used the development build at `a7100d7d`. These measurements
predate the separate texture filter and temporary height storage changes. The
GeForce GTX 1080 Ti used Vulkan, NVIDIA driver 560.94, and reported a maximum
texture dimension of 32,768. A QA-only mixin recorded rendered frames and
controlled the copies. All product archives remained unchanged.

| Loader | Product JAR SHA-256 |
|---|---|
| Fabric (original) | `ff861b52c53154350d9f0ebd33e8bc3dd80d82affb9e4175790d1dc6074df376` |
| NeoForge (original) | `101378e02a9450cac859a15d5e71ffb1e05e0a161ea8715aba28a13374bd438b` |
| NeoForge (batch repair) | `12fabca3760bce3c4aa82f79d518082d7318e6304155de16c17e2ac978c41797` |

## Combined build check

After integrating the filter, height storage and batching changes,
the same Large High route ran again on NeoForge 26.4.1 with the 26.4
development JAR at `db655602`. The client displayed all 17,268,144
vertices, updated the Atlas after edits, then disconnected and reopened
the copied world. All 49 lamps survived on disk. The first complete Atlas
appeared 13.34 seconds after opening and 7.78 seconds after reopening.

All four matched daylight and night views were pixel-identical to the
earlier batch repair. Over 99.73% of seam and rejoin pixels matched.
Six surface updates coincided with possible stalls of 37.77 to 66.54 ms.
Travel frame time at the 95th percentile was 19.59 ms. For live edits the
95th percentile was 8.95 ms, with a 51.21 ms frame. This single repeat
checks integration and leaves occasional frame spikes for investigation.

NeoForge SHA-256
`f52636c5370336a2e70cf4cd2a5de6d192931524a4f9dacf72a44cfbf53c7b2a`.

## Timing the release of staging memory

An additional paired 26.4.1 NeoForge replay used the same Large terrain,
High detail, a 24-chunk view and a 4 GiB Java heap on a GTX 1080 Ti with
Vulkan. The old renderer freed completed CPU buffers in five render-thread
calls lasting 53.69 to 83.13 ms. The revised renderer queued that work
on the existing serial surface worker. The six measured releases there
took 51.17 to 75.42 ms. GPU objects still close on their owning thread.
A discarded upload follows the same order as a completed one.

Both runs saved the 49 test blocks and rejoined. The matched day, night
and village-night shots were identical. The other views matched at least
99.5% of pixels. These timings isolate the cleanup work. One texture copy
took 134.56 ms in the second run, so a client can still stall during a
graphics operation. Keep Medium as the default.

## Editing a complete High Atlas

When a complete High texture maps one pixel to each source column, it
does not need a second display grid. Keep the existing source limit and
retain 64 MiB of pixels as a reference on a Large world with a 4 GiB
heap. Reduced views, incomplete images and smaller heaps still use
their own limits.
The optimisation does not increase the maximum eligible source size.

On the same 26.4.1 NeoForge route, the median worker CPU time for four
intermediate updates dropped from 2,809 ms to 248 ms including mipmaps.
The updated renderer touched 57 to 611 texels and repacked 294,912 to
753,072 vertices per update. The main edit reused 116 of 118 GPU pages.
All 49 test blocks survived rejoin. The day, night and village-night
views matched the previous replay exactly.

The Java heap peaked at 2,676 MiB with no full collection. The first
draw still took 8.84 seconds after the world became playable and the
first mesh upload had a 26.78 ms step. This change targets live edits.
These worker timings do not measure frame rate.

On the same revision and route, first draw after the world became
playable took 6.35 seconds on Medium and 8.84 seconds on High. After
rejoining it took 3.45 seconds and 4.74 seconds respectively. Peak
dedicated GPU memory was 889 MiB and 975 MiB on the test machine.
In a separate Small world, all 49 placed lanterns were present on
disk with all 49 Atlas entries at light level 15. Four matched
views of that world were pixel-identical before and after the change.

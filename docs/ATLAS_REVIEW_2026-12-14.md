# Atlas development review, 14 December 2026

This work is on the local Nether prototype branch. Measurements come from
one Windows desktop with Java 25. Release qualification is separate.

## Preparing and uploading the initial Atlas

The wall painter now computes a panel layout once, reuses repeated rows
and builds both rims together. It streams two rows at a time through the
smaller texture levels. The original and revised implementations produced
the same combined mip hash `39c976c00b06e3f9` over 180 inputs. In a
standalone worker measurement the wall pass went from about 1.74 s and
90.8 MiB allocated to 228 ms and 4.0 MiB. Uploads are divided into 8 MiB
batches. A matched flight reduced the largest observed wall upload from
20.86 ms to 2.84 ms. A driver allocation can still exceed the target.

The first mesh simplification combined height and upper-material work
using short-lived column and band arrays. It matched 20,923,920 vertices
across 240 cases, including UVs, colors and layer placement. This check
preceded the intentional changes to canopy shape and shading below.
GPU pages now use a compact key over the actual visible bytes and page
shape. Ownership moves only on successful publication.

For edits the worker can update just the relevant cells, material
neighborhood and reduced texture levels. The renderer compares 64 by 8
texture blocks against the specific reusable GPU target, even after
skipped revisions. Dense edits, incompatible sizes and first builds
retain the full path. In a recorded flight this changed the upload from
5,592,384 to 317,504 texels. Two seam edits needed 2,560 texels instead
of 31,744. Those counts measure upload volume. Transfer time depends on the driver.

| Worker preparation on the same saved forest | Full | Incremental |
| --- | ---: | ---: |
| Two seam samples, Medium | 334.73 ms | 3.55 ms |
| Structure, Medium | 330.87 ms | 6.04 ms |
| Flight changes, Medium | 334.56 ms | 56.91 ms |
| Day cycle, Medium | 330.34 ms | 29.39 ms |
| Structure, High | 219.10 ms | 3.60 ms |

Seven measured pairs followed two warm-ups. Output pixels, heights and
hashes matched. In a separate live transfer the median preparation of
100 progressive revisions fell from 233.61 to 6.39 ms. The same 16,384
tiles still took about 102 seconds to arrive at the normal rate.

For a 32,768 by 512 source the horizontal reduction now works directly
from pairs of samples, preserving coverage, lighting, color and height.
A full comparison of all 8,388,608 output pixels matched, with median
preparation falling from 1,856 to 743 ms. An edit affecting 266 output
texels took 6.43 ms. The wide incremental path needs at least 4 GiB
maximum heap. The texture and source snapshots cost additional memory.

## Joining, loading and reconnecting

On an in-process connection a client may request an immutable snapshot
from the owning server thread. It must identify the same complete world,
grid, geometry, revision and fingerprint. The request times out after a
second. Disk and network fallbacks remain available. On a stale-cache
26.4 NeoForge flight the interval between a ready server and detailed
client terrain fell from 104 seconds to 2 seconds. A separate Fabric
check took 3 seconds. These timings exclude generating a fresh world.

A long, cold network join gets a small overview first. The server
samples the complete Atlas into the existing preview format. The
client smooths the overview across the X seam, clamps the width and
keeps each texture's haze during the crossfade. Detail nearest the join
arrives first. The overview never counts toward completion. A forced
cold transfer received about 22 KiB of preview in the first second.
All 16,384 detail tiles still took 103 to 104 seconds. Waiting for an
ordered commit before saving the initial full download reduced the
observed client cache writes from fourteen to two. Interrupted partial
worlds, disconnects and later edits keep their save paths.

For recently disconnected users the server keeps up to 32 revisions
and 64 distinct changed tiles. Repair happens privately and requires
the complete fingerprint before publication. In a two-client test a
recent stale copy needed five tiles. After a server restart, without
history, the same old cache needed a full download. An exact reconnect
needed no initial tiles. In each case edits and undo on both sides of
the seam reached both clients and all three saved cache hashes agreed
within that run. A first test incorrectly expected a fixed revision
despite unrelated natural updates. The corrected probe checks the
committed data and actual revision. The later large-edit test is below.

## File integrity and local editing

The cache and tile readers now check the entire input before installing
an update. A truncated tile previously changed 255 cells before failing.
It now changes zero. Invalid presence flags previously inserted two
cells. They now fail before changing either one. A step-eight grid
presented to a step-two load is rejected for both current and legacy
paths. The Python recovery reader uses the same presence rules.
Format 11 and the v4 tile layout are unchanged.

| Operation | Previous | Revised |
| --- | ---: | ---: |
| Read complete file | 527 ms | 146 ms |
| Write complete file | 976 ms | 661 ms |
| Encode 16,384 tiles | 355 ms | 44 ms |
| Apply all tiles | 475 ms | 106 ms |
| Apply unchanged tiles | 407 ms | 40 ms |

Seven measured rounds produced byte-identical complete files and
tiles. Encoding allocations fell from 97.5 MiB to 49.25 MiB. Separately,
reusing immutable data brought the median cost of a full-density
snapshot from 58.5 to 29.2 microseconds.

The dirty-cell queue now allocates by affected page and batches tile
publication. In eleven-round standalone measurements 600 scattered
edits fell from 105.6 to 1.32 ms and publishing 4,194,304 samples fell
from 36.7 to 11.9 ms. Publication allocation dropped from 102.2 MB to
1.94 MB. The tradeoff was a slower synthetic burst of 100,000 unrelated
cells, 6.13 to 7.47 ms. Deferred work and the selection order remain
covered by a mixed-operation reference test.

## Terrain detail, shorelines and drawing

* The old surface fingerprint missed 17 of 30 shoreline changes when
  the upper-layer hash had already set the water bit. The updated
  fingerprint caught all 30. Tracking changes by immutable page reduced
  one-cell fingerprint time from 8.64 to 0.083 ms at Medium and from
  30.52 to 0.056 ms at High in the standalone forest test.
* The client can keep one worker staging allocation up to 4,194,304
  texels for up to 14 seconds. This costs up to 21.34 MiB of native
  memory. In 1,044 comparisons of texture levels, small edits gave the
  same bytes in 2.19 ms compared with 16.30 ms for a full rebuild.
  A 46,080-texel burst took 2.22 ms compared with 16.03 ms. Cancellation
  and concurrent shutdown were exercised with live native allocations.
* The shader now calculates the correct three-dimensional fog distance,
  uses the actual texture dimensions during crossfades and preserves
  sharp texel centers when magnified. It computes derivatives before
  discarding hidden fragments and skips unused material lookups. The
  change to sample placement in the shader saved about 0.038 ms in an
  isolated 48-view test. Coverage and depth matched. Four pixels changed
  by at most five color levels. Later detail changes have their own costs.
* The first visibility filter skipped whole pages safely behind the
  camera. In 96 OpenGL views color and depth matched exactly, with
  submitted vertices falling from 186.7 million to 134.0 million.
  The mean of the per-view GPU timer medians fell from 0.192 to
  0.157 ms. These timings describe one render pass on a GTX 1080 Ti.
* Close trees now have level crowns with shaded sides and visible ground
  below. Bright raw grass and plant swatches beneath leaves follow the
  texture brightness. Water visible through gaps in foliage has a
  consistent deep-water color. The crown centers line up with floor
  samples across the seam. Against independent intermediate samples in
  the saved forest, crown footprint intersection over union rose from
  0.367 to 0.549 and mean height error in overlapping cells fell from
  1.49 to 0.68 blocks. The first split increased vertices about 3%.
  Distant crowns are still an approximation, especially at short view
  distances. See the later per-quality refinements below.

## Short-distance forest shading

Visual profile 17 uses the four neighboring vertical intervals of a Medium
split surface to estimate how much of the sky reaches the upper face. Each
neighbor contributes up to four blocks immediately above it, including
across the X seam. Short sides, undersides and covered floors get less sky
than exposed tops. Elevated decks that store the lower surface keep their
palette and actual floor colors. Covered water retains its deep-water tint.
The stored upper surface can be leaves, logs or a low built roof. Format 11
does not identify the exact material of that interval.

The adjustment changes emitted colors only. It adds no texture lookups,
vertices or extra draw calls. The split layer still has a finite range and
coarse trees can differ visibly from the full models, especially at short
render distances.

A fixed 1280 × 720 noon view from the same world compared two forest
patches against live chunks at view distance 32. For the rectangle from
(723, 301) to (962, 409) exclusive, mean RGB-weighted brightness at four
chunks went from 79.99 to 61.60. The reference was 58.91. A second patch
from (697, 239) to (897, 297) went from 80.25 to 59.52 against 60.35.
Each comparison sampled every second pixel, using RGB weights 0.2126,
0.7152 and 0.0722 on the encoded 8-bit values. The test measures one
forest in daylight. Wind, canopy shape, other biomes and pack lighting
are outside this comparison.

## Reusing the displayed ground mesh

The serial surface worker keeps an identity per 16 columns of its canonical
one-block source when it can track incremental edits. A changed column gives
its group a new identity. The comparison is against the displayed mesh.
If an intermediate job is abandoned, its edits remain visible to the next
comparison. A fresh worker or a full texture rebuild starts a new set.

When a whole ground page maps to unchanged segments, including a two-segment
sampling margin on either side, the renderer can retain the displayed page.
The first and last segment are neighbors. The first trial rebuilt the rims and split
layers on every geometry change. The later rim optimization below keeps
unaffected wall pages as well. The worker emits only the remaining
pages into a dense buffer, preserving the original draw order and logical
layer offsets. A packed page occupies space in that buffer even when the
render thread subsequently identifies its content as identical. The old
GPU pages belong to the displayed mesh until the staged upload publishes.
A changed layout, size, color, incompatible page stride or untracked grid
falls back to the full worker path.

On the 16,384 by 256 forest, Java 25 paired 24 Medium and 20 High builds.
The compressed vertex and index data, page bounds and layer offsets matched
a full build throughout. The timed interval includes mesh creation, emission,
compaction and key construction, excluding Atlas sampling and GPU upload.
Each case used three warm-up pairs then nine measured pairs on Medium and
seven on High. Some rounds also included an unpublished earlier edit.

| Worker median | Full | Incremental |
| --- | ---: | ---: |
| Medium, two cells | 126.0 ms | 44.8 ms |
| Medium, 96 by 64 edits | 126.1 ms | 45.4 ms |
| High, two cells | 767.1 ms | 67.9 ms |
| High, 96 by 64 edits | 783.3 ms | 74.2 ms |

A 26.4 NeoForge flight at 32 chunks used 845,718 packed vertices when
refreshing a 2,172,822 vertex display. The camera recorded 812 motion
frames with a maximum of 29.25 ms. A separate south-rim setup frame took
58.47 ms. These timings describe one machine and world.

## Retaining unchanged rim sections

Each wall segment includes both rims, crest quads and the terrain edge
below them. A page boundary can pass through that sequence. The worker
keeps the original order, emits only the required part of a crossing
segment and skips a crest point only when both incident segments are
retained. A mixed ground and wall page is rebuilt if either part changes.
Wall height, alignment plane, seed and full saved style must also match.
The last page and variable-length split layers remain on the full path.

On the same forest, another 20 paired runs per quality checked every
compacted page and layer offset. Seven measured pairs per edit pattern
followed three warm-ups. Median worker times in milliseconds were

| Edit | Full | Ground and rim reuse |
| --- | ---: | ---: |
| Medium, two cells | 116.63 | 35.46 |
| Medium, 96 by 64 cells | 117.38 | 35.79 |
| High, two cells | 697.60 | 22.40 |
| High, 96 by 64 cells | 706.35 | 21.93 |

In a muted 26.4 flight at High and view distance eight, the first
local revision packed 393,216 vertices for a 13,959,168 vertex display.
The GPU retained 93 of 95 pages. Motion took 10.05 ms on average, with
18.76 ms maximum over 820 frames. The native run and synthetic timing
pairs have different changes and warm-up conditions.

## Whole-page visibility

The primary perspective pass tests the conservative bound of each packed
page against the eye plane. It keeps possibly intersecting pages, including
the range through which split floors can move. This test is disabled for
alternate views, deferred rendering, unsupported coordinates and uncertain
bounds. A view-owned bit set covers large meshes beyond the former 64-page
mask. Draw callbacks retain their own result.

A GTX 1080 Ti test rendered the forest with no page rejection, the 64-page
limit and the full mask. Color and depth matched at every pixel in 96
1280 × 720 views per quality, including wrap, axis and correction changes.
On Medium the old and new masks both submitted 133,991,010 vertices across
the set. On High they submitted 935,608,320 and 771,538,944 respectively.
Mean per-view GPU timer medians on High moved from 0.778 ms to 0.660 ms.
The comparison covers this surface draw only.

## Temporary mesh storage

Sparse patches keep full rim rows and the original per-layer coordinate
system. When at least one quarter of the ground lattice can be omitted,
they allocate positions, heights and side materials for the retained
columns only. A reverse lookup preserves the original UVs. Accesses to
already canonical Atlas columns skip division, with full floor-modulo
wrapping for all other inputs.

For the same two edit patterns, a replay with seven measured pairs per
case and quality showed median Java heap allocations per patched mesh of
9.81 to 5.02 MiB on Medium and 51.23 to 4.65 MiB on High. These figures
exclude direct buffers and GPU memory. Full and compact mesh bytes matched
in all 40 pairs including warm-ups.

## Server sampling and edit batches

A capture now keeps one short-lived cursor for the loaded chunk. The world
surface, block state and top classification serve the omission check, the
stored sample and the optional second layer. The cursor never crosses a tick
or a capture call. Positions passed to other samplers remain immutable.

An instrumented 26.4 NeoForge client compared both implementations on the
integrated server thread in one disposable world. All 73,984 positions and
block states in 289 loaded chunks matched, including all 4,615 nonzero
layer descriptors and 25 that stored the lower floor. With the first 50
rounds excluded, 125 six-chunk batches timed the two implementations in
alternating order twice each. Median per-chunk results follow.

| Spacing | Before | After | Allocated before | Allocated after |
| --- | ---: | ---: | ---: | ---: |
| 1 block | 60.00 µs | 48.93 µs | 19,968 bytes | 6,208 bytes |
| 2 blocks | 19.91 µs | 15.15 µs | 6,144 bytes | 1,600 bytes |

These measurements cover surface selection and layer capture only. World
generation, biome colors, block lighting and transport add separate costs.

After a successful direct edit sample, the side queue can retire the same
cell if all four neighboring heights came from the same loaded chunk. A
boundary still needs a second pass because an adjacent chunk's stored
height may lag. Failed or deferred samples retain their work. At spacing
one, the aligned 96 × 64 regression retires 4,704 of the 6,464 side
samples when all direct samples succeed.

A dedicated 26.4 NeoForge run with two clients first repaired a joining
cache from revision 822 with four tiles. It then placed and removed 6,144
blocks across X zero. Both clients persisted all 6,144 expected heights
at revision 852 and again at 871. All 6,468 cells including the one-block
border matched the original 12 bytes per cell after removal. Seventy
other cells changed naturally. The server and both clients stopped
normally with identical compressed Atlas files (SHA-256
`4196a0540457df9466d3d14906914544172c09fc950fe5cf5f260c685891a095`).

## Mesh emission and indexing

The emitter keeps the segment and band already used to visit each quad.
This eliminates both the reverse array for compact pages and divisions to
recover coordinates from a flat vertex index. Ordinary faces can share
four UVs across both triangles. Either a distinct steep-face color or a
floor descriptor takes the original per-vertex path.

Indexing uses an unsigned 16-bit lookup table with zero reserved for an
empty slot. Unique vertices can move forward in first-use order without
overwriting unread input. A page that reaches the index limit or would
grow is expanded backwards before submission. The index of an emitted
vertex never exceeds its position, so this preserves the original
triangle bytes. Unaligned reads and writes use a bounded Java memory
segment over the existing buffer. No new native allocation is involved.

A seven-way Java 25 comparison on the same buffers measured 11 passes
after three warm-ups. Median indexing time fell from 27.98 to 22.37 ms
for Medium (2,161,524 vertices), and from 203.20 to 156.94 ms for High
(13,959,168 vertices). Both compacted buffers matched their original
SHA-256 digests. A separate set of 16 full and incremental pairs per
quality included updates at both ends of the ring and skipped revisions.
Every draw page and layer offset matched the preceding implementation.
The full High worker median for the small-edit case fell from 737.84 to
611.23 ms and the incremental median from 23.43 to 20.82 ms. These are
background CPU times. Rendering remains asynchronous.

The 26.4 four-chunk control crossed the seam and captured both rims.
It measured 821 motion frames, averaging 10.05 ms with a 20.44 ms peak.

## Scaled and Low textures

The worker maps changed source blocks to unique display samples before
averaging water coverage. A Low sample covers up to 64 source blocks.
For a rescaled texture, mark the bilinear footprint of each sample and
one more texel for neighbor shading, wrapping X and clamping Z. Partial
images still use the same nearest known sample or preview, with the
original water and light interpolation. Width changes invalidate the
previous frame even when its total pixel count is unchanged.

This path only retains a source up to twice the worker's existing output
pixel limit. A dense edit, world change, preview change or switch to a
complete Atlas uses a full pass. Tests cover all three qualities, source
steps from 1 to 16, both rims, both ends of X and irregular texture sizes.

The 16,384 by 256 source used a 4,096 by 256 Low texture in this comparison.
After two warm-ups the following medians cover seven alternating full and
incremental pairs. Every pixel, display fingerprint, height fingerprint
and return to the original matched.

| Change | Updated texels | Full worker | Incremental worker |
| --- | ---: | ---: | ---: |
| Two blocks at the wrap | 344 | 175.63 ms | 1.12 ms |
| 88 by 78 structure | 2,670 | 171.19 ms | 3.25 ms |
| Saved flight changes | 12,858 | 176.30 ms | 34.65 ms |
| 128 incoming tiles | 9,288 | 48.29 ms | 4.59 ms |
| Two blocks with a texture-limited Medium display | 52 | 276.66 ms | 0.85 ms |

The muted 26.4 Low flight measured 820 motion frames with a maximum
of 21.61 ms. Its two live updates prepared 5,020 and 564 texels in
15.17 and 3.26 ms, respectively. Earlier Low flights rebuilt the full
texture on each revision. Native world updates vary between runs.

## Low texture relief and shoreline color

Visual profile 18 keeps the Low eight-block geometry and existing texture
limits. On a completed finer Atlas, each texel now averages the actual
colors in its footprint. The slope uses the source height at the center.
The light channel still combines the mean and peak. Incomplete grids use
the same placeholder as before. At integral horizontal scales a direct
center height and packed color and light reads avoid bilinear material
lookups that would be discarded.

The same Low replay as above measured 121.05 ms for the full seam case,
118.78 ms for the structure and 115.59 ms for flight edits. Updating
only the affected texels took 1.54, 3.34 and 24.81 ms respectively.
All five cases matched the full result in both directions. The new
path updates 32 texels for the seam edit and 11,097 for the saved flight.

On a matched 8-chunk 26.4 flight, the forest in the after-crossing view
(x 676–840, y 264–304, every other pixel) changed from mean luma 92.37
to 88.23, with High at 85.81. Mean absolute horizontal luma difference
at two pixels increased from 1.66 to 2.74, with High at 3.42. Open water
(x 340–376, y 413–429) was 81.11, 81.00 and 80.99 respectively.
These comparisons use 0.2126 R + 0.7152 G + 0.0722 B in the captured
eight-bit image. They describe this scene only. The new flight measured
818 motion frames, maximum 21.92 ms. Low still has visibly coarser shapes.

## Multiplayer tile reuse

One server tick can now reuse an encoded tile for multiple viewers in the
same world. The cache is lazy, skips single-player worlds and holds at most
16 distinct tiles. Reentrant editing invalidates the batch using the current
content fingerprint, even before a revision advances. Both loader transports
only read the payload bytes. Each player keeps their own ordering, budget
of eight tiles per tick and final revision acknowledgement. Network traffic
per player is unchanged.

A Java 25 replay encoded eight full tiles per player per tick from the
saved Atlas. Medians of seven alternating 128-tick runs after three warm-ups
show the cost of the encoding loop, excluding network writes and game work.

| Players | Distinct eight-tile groups | Original µs/tick | Shared µs/tick | Allocated bytes per tick before → after |
| ---: | ---: | ---: | ---: | ---: |
| 2 | 1 | 36.30 | 19.59 | 50,816 → 26,016 |
| 20 | 1 | 267.02 | 22.39 | 508,160 → 29,472 |
| 20 | 2 | 262.90 | 32.61 | 508,160 → 55,088 |
| 20 | 20 | 278.75 | 280.06 | 508,160 → 508,976 |
| 2 | 2 | 28.56 | 28.40 | 50,816 → 51,632 |

A 26.4 NeoForge dedicated server and two muted clients used a complete
4,194,304-cell save. A late subscriber caught up from revision 822 with
four tiles. Both peers persisted all 6,144 edits across the wrap at revision
852 and the undo at 949. The 6,468 records including the one-block perimeter
matched their original bytes. Seventy other cells changed as the world ran.
All three compressed final files shared SHA-256
`4c20c038adf5d5cac14c49a9e22fa487f247ab0e0c7996270afda88c2dee8917`.
The two-client run checks behavior. The 20-player measurement is a replay.

## Refreshing an existing Atlas

The maintenance command previously spent a separate tick starting each
saved chunk read. It now admits the successor in the tick that consumes
the previous result. There is still only one outstanding read. At most
one chunk is applied per tick. The live chunk wins, including after a
new visit during the read. The 64-task backpressure gate defers admission.

Two disposable 26.4 NeoForge dedicated servers scanned the same 16,384
coordinates. In the first 30 seconds at normal speed the original scan
checked 313 chunks in 627 ticks and the new one checked 625 in 626 ticks.
After this window both private servers used a 200 TPS target to check the
rest of the scan. The elapsed time for the accelerated portion is not a
normal-play benchmark. Both scans changed 154 chunks and 34,624 cells,
skipped 13,983 unavailable or ineligible chunks in this mixed-version save
and recorded zero errors. They preserved every height, presence flag, light
and water value. All 4,194,304 records matched between scans. Both final
compressed saves at revision 952 had SHA-256
`dbff53c5add484f1873697a5b36daa8193fb9b42fc476f76b01e0ebbb8ed2cf0`.

Old-format chunks still wait for a normal visit. The command does not
convert a save or force chunk generation.

## Terrain sampling and camera bounds

The Archipelago sampler now rejects islands beyond the maximum reach of
the two shoreline waves before computing their sines. Their amplitudes sum
to 0.095, so a normalized distance of 1.1 cannot influence a block.
Continuous rivers reuse the six seed-derived amplitudes and phases.
All adapters use the same density adjustment. In 26.1 and 26.2 only
consecutive positions that report the same X and Z can share a calculation.
The 26.3 and 26.4 volume samplers keep their distinct iteration orders.
The experimental 26.4 Nether also reuses the X and Z blend weights down
a column. The canonical coordinate fast paths retain the previous modulo
operation on exterior images. The camera envelope uses both radial
endpoints, with one sine and cosine per angle.

A deterministic comparison across five ring sizes and six seeds sampled
245,760 columns, including negative and fractional coordinates. The rolling
hash of the 983,040 original and revised double outputs was the same
(`acee5a1798484b04`). The 26.4 single-process tests used four warm-ups and
nine timed rounds. All rows compare matching outputs.

| Isolated operation | Before | After |
| --- | ---: | ---: |
| 262,144 island samples | 238.62 ms | 46.20 ms |
| 262,144 river samples | 58.98 ms | 23.97 ms |
| 4,194,304 pairs of annular coordinates | 43.12 ms | 19.59 ms |
| 524,288 camera envelopes | 56.36 ms | 37.17 ms |
| 4,194,304 shortest wrapped deltas | 27.52 ms | 11.58 ms |

A separate Minecraft 26.4 compiled sampler replay used a small deterministic
density function to isolate wrapper overhead. Each row represents 196,608
values with a full output checksum. Every strided element also matched
scalar sampling. These timings do not estimate total generation time.

| Compiled volume | Before | After |
| --- | ---: | ---: |
| Archipelago and river, four 32 × 48 × 32 volumes | 220.18 ms | 3.98 ms |
| Archipelago and river, 256 small 4 × 48 × 4 volumes | 222.91 ms | 2.14 ms |
| Nether across both seams, four 32 × 48 × 32 volumes | 2.66 ms | 0.56 ms |
| Nether across both seams, 256 small 4 × 48 × 4 volumes | 2.84 ms | 0.68 ms |

The 26.1.2 Fabric test run initially failed while constructing a chunk
position before registry bootstrap in the new recolour test. Explicit
test setup fixed the error. Both loaders passed the repeat. This did not
require changing the runtime scan.

## Exact color preparation

One 64 KiB channel table stores the existing curved water tint at complete
coverage. Other coverage values still use the original formula. The tests
exercise every possible channel and peak pair and the 16 atlas water levels.
Bounded terrain shading rounds the scaled channels directly. Low textures
resolve integral power-of-two strips of up to 256 samples using separate
16-bit channel sums. Other shapes keep the general resampler.

A replay of the same saved flight with no new lighting compared seven
full and incremental worker passes per level after two warm-ups. The
full preparation medians were 113.40 → 77.81 ms at Low, 255.94 → 232.42 ms
at Medium and 164.61 → 142.31 ms at High. The complete texture checksums
matched at all three settings. Each sparse result and its reverse matched
the corresponding complete rebuild pixel for pixel. These measurements
exclude the mesh, memory transfers and frame rendering.

## High and Low forest light (profile 19)

High and Low collapse the sampled canopy onto a single surface. The
worker now shades its dry recesses and steep edges using the nearest
recorded crown and neighbouring heights. At least 37% of the material
colour survives even in a deep recess. A mixed footprint containing
water or a raised deck bypasses the extra shading. Emissive light stays
in alpha. Medium keeps its separate crown geometry and shading.

The two 26.4 builds passed 660 cases each. Against the saved flight,
incremental and full preparations matched exactly at each level, both
on edits across the wrap and on the larger flight update. That update
took 25.82, 26.85 and 22.53 ms on the worker at Low, Medium and High,
compared with 103.69, 237.36 and 156.42 ms for the full computations.
The extra shading costs some of the previous full-pass savings.

A native 26.4 flight at eight chunks used the same two rectangles as
the first section. In the second rectangle, High went from 87.76 to
72.44 and Low from 90.20 to 75.98. The 32-chunk reference was 60.35.
An open water control from (340, 413) to (377, 430) stayed at 80.99 on
High and 81.00 on Low. Those measurements compare builds at the same
distance. Real water under 32-chunk lighting was brighter.

## Medium forest light beyond the split (profile 20)

Medium uses its split geometry only within a camera-relative band.
Beyond that band the saved canopy collapses into the ground texture.
An earlier pass shaded the separate roof but left this distant texture
bright. Use the same dry-footprint shading at all three settings. The
roof shader compares texture brightness to a shaded roof, with a 0.68
reference factor, to avoid applying the same shadow twice. Uncovered
decks, live chunks, depth and the near and far coverage windows are
unchanged.

On the first development build the 26.3 and 26.4 shader adapter still
compared against the unshaded roof. The 4-chunk view matched the
uncompensated experiment. A regression now compares the complete Atlas
fragment logic on both shader interfaces, including helper functions and
the main program, independently of declarations and comments. Both fixed
26.4 JARs contained the corrected shader. Both passed the hardware
coverage probe across its 377 camera and display settings.

In the first 4-chunk forest patch the prior unshaded far texture gave
61.60, double shading gave 56.91 and compensation gave 59.81, against
58.91 for real trees. The second patch shifted from 59.52 to 58.02
against 60.35. More distant terrain on the opposite bank, in the
rectangle (501, 253) to (541, 290), went from 78.89 to 62.58. That
is a reduction in the difference between adjacent forests, not a match
to the fog or colours of a particular biome. The open water control
remained at 71.34. Motion took 10.05 ms on average, with a maximum
of 17.72 ms across 820 frames.

## Prototype integration check

After the generation changes, build review.37 from local commit
`f0b8e93` passed 7,762 Java test executions across the twelve version
and loader combinations. The GPU check showed no exposed background in
its test region in 4,524 draws. The Python suite ran 525 tests with
four skips. Native 26.4 clients on both loaders captured three views
at noon, dusk, night and in rain in a copy of the same forest.

The same NeoForge JAR ran four Survival portal crossings on a copied
integrated save. A fresh dedicated server added six crossings by two
players, then two more after a save, stop and rejoin. All twelve took
80 server ticks each. The two dedicated clients had full health on
arrival. The server reported 3.446 seconds behind during login and
fixture setup, before the first portal entry. The Windows debug logger
also reported the existing Netty native transport probe exceptions on
startup. Both clients and the server exited normally in both sessions.
The tests used external drivers, muted clients and isolated saves. They
cover the experimental Nether on NeoForge 26.4. They do not qualify a
release or establish support for this feature on other versions.

## Reusing untouched crowns and decks

An edit to ordinary ground need not repack the rest of the forest.
The incremental worker gives the split surface a new identity on any
added, removed or altered layer or change to its height or colour.
It compares against the mesh actually on display, including through
abandoned intermediate jobs. Matching geometry, wall parameters and
layer identity let the renderer keep all pages that contain only split
faces, including the partially occupied final page. The prefix of a
mixed page is rebuilt along with its wall. The adapter receives separate
draw offsets and never receives the worker's saved copy.

The first scheme used the affected ground pages to decide which crown
pages could remain. It saved less than a millisecond on the forest
replay. Tracking the actual layer inputs made a larger difference.
The following times cover creating, packing, indexing and hashing the
mesh on one worker. All paired runs compared every meaningful byte of
the indexed pages, their bounds and every layer offset to a full rebuild.

| Forest replay | Previous sparse median | With layer reuse | Full reference |
| --- | ---: | ---: | ---: |
| Two cells by the wrap | 33.24 ms | 21.21 ms | 103.33 ms |
| 96 by 64 area, leaving layer samples intact | 34.01 ms | 21.47 ms | 102.99 ms |
| Wrap, mixed wall and layer page | 28.99 ms | 23.59 ms | 100.17 ms |
| Area, mixed wall and layer page | 29.48 ms | 23.66 ms | 99.51 ms |

Each row had three warm-ups and eleven measured pairs for the default
style or nine pairs for the mixed-page style. A separate 24-pair run
included layer changes and intermediate edits never published to the
GPU. The two 26.4 loaders passed 662 tests each, including regressions
for a changed crown, removal, conversion to a deck and a consumer that
modifies its own draw-offset array.

In a separate 26.4 flight at twelve chunks, the first local update
retained 11 of 15 GPU pages. That edit changed split geometry and
packed 548,838 vertices. The camera recorded 819 motion frames with
an average of 10.06 ms and a maximum of 24.26 ms.

## Distant cliff and canopy texture (profile 21)

The shader keeps a two-block scale visible after the one-block and
smaller variations become subpixel. It uses the two projected axes that
cover the most surface area, so a steep wall with constant texture
coordinates still shows variation. The effect disappears by the nearer
of 1,280 blocks or 45% of the circumference, before longitude changes
sign. The new scale uses the existing derivatives and no extra texture
fetch. Pure water, the ring walls and top faces of raised decks bypass it.

The candidate comparison varied camera, distance, correction, texture
crossfade and arrival mode over 48 views of a full 2048 by 1536 target.
Depth and the covered pixels were identical in every view. The mean
of view-level GPU medians increased from 0.1843 to 0.1885 ms on the
GTX 1080 Ti. The packaged shaders passed 377 coverage checks on each
26.4 loader. Those timings are for the isolated Atlas pass.

A twelve-chunk view over the lake showed a flat rock face. The standard
deviation of brightness in the rectangle (445, 304) to (460, 327) went
from 1.19 to 8.95. Open water at (401, 357) to (443, 368) stayed at
86.29. In the first four-chunk forest rectangle, mean absolute horizontal
brightness difference at two-pixel spacing went from 3.53 to 4.61.
Full chunks remained more detailed at 7.71. The measured four-chunk
flight recorded 818 motion frames, averaging 10.07 ms with a maximum
of 22.29 ms. The closer view still shows simplified tree shapes.

## Map controls and status updates

The running and paused screens at a scaled 320 by 240 overlapped the Stop
button by seven pixels. The detail toggle overlapped Return to game by
three pixels, and its explanatory text extended beyond the window. Their
original overlap was reproduced in a live job on a copy of the forest
world. The new layout pairs the actions when vertical room is limited,
switches the two lines of help in place, and fits every technical stage.
The text panels use a translucent backing for contrast against the sky.

The screen now formats each immutable progress snapshot once and keeps
control widgets while their action, permission and world remain current.
Opening the screen requests a fresh snapshot. Only an absent initial
status needs a retry, at most once per 20 client ticks. Tab changes and
ordinary progress updates no longer send status requests. The server
still makes every permission decision.

The layout test covers every scaled height from 240 through 1080 at six
widths including odd values. Two muted NeoForge 26.4 sessions captured
nine states each at scaled 320 by 240 and 640 by 360. Both had zero
button overlaps or out-of-bounds controls. The normal Atlas UI fixture
also passed on Fabric and NeoForge 26.4 with 13 screenshots each,
including confirmation, reopen, pause, resume, cancel, retry, completion,
a revisioned edit and a clean disconnect.

## Medium tree and deck transition (profile 22)

A four-chunk flight showed a second boundary beyond the live chunks.
Separate roofs were already blending back into sloping ground within
roughly 200 blocks. The minimum span is now 288 blocks before applying the
player's existing width multiplier. At the default width of two the outer
edge moves from 236 to 620 blocks at four chunks. The near reveal, floor
coverage and the outer quarter used for the fade are unchanged. The CPU
uses the same width as the GPU to restrict which roof faces it submits.

A GPU experiment compared the original selection, a tighter bound and
minimum spans of 192, 288 and 448 blocks. All 620 colour and depth checks
matched drawing the full mesh with each respective shader. They covered
every render distance from 2 through 32 at three widths. On this forest,
the mean of the per-view GPU timer medians rose from 0.1669 ms to 0.1685 ms
with 288. The 448 trial took 0.1700 ms for little further benefit.

The four-chunk crossing retained distinct crowns along the river on the
16,384-block save. A newly generated 2,048-block save showed the same
improvement on a twelve-chunk hillside. At twelve chunks the older
save also has a patch with no recorded upper spans. On that patch the
original and extended passes matched. Old-format and unfinished chunks
need a normal visit to refresh them. Extending the band cannot supply
missing samples. The rebuilt four-chunk flight recorded 820 motion frames
with a maximum of 24.74 ms. Both 26.4 loaders passed the packaged coverage
probe and development tests.

## More precise rejection behind the camera

The GPU buffer page is still 147,456 vertices. The worker bounds eight
runs within a full page, including every indexed vertex between the
lowest and highest referenced slots. References into a previous run,
an unsigned short above 32,767 and a partial last run are covered. The
renderer joins adjacent visible runs into one draw inside each existing
buffer and layer interval. Missing bounds keep the run visible. No new
frustum, near or far plane test is involved.

A five-way comparison used the 16,384 by 256 forest at 1280 by 720.
The table reports mean submitted vertices and mean GPU times across
124 views per setting. Each time is the median of 11 GPU samples per
view. The run sizes traded a little extra work on the mesh worker and
CPU for fewer vertices per frame.

| Detail | Full page mask | Eight runs | Before, ms | After, ms |
| --- | ---: | ---: | ---: | ---: |
| Medium | 1,363,636 | 1,089,284 | 0.1661 | 0.1526 |
| High | 7,604,686 | 7,289,063 | 0.6406 | 0.6183 |

At High, eight subdivisions took 5.65 microseconds to select in one
CPU view, compared with 2.15 for whole pages, 11.59 for sixteen and
24.56 for thirty-two. Building the eight-part bounds took 6.02 ms for
a full Medium mesh and 34.88 ms for a full High mesh on the worker.
Unchanged pages keep their bounds. These timings isolate Atlas work.

The implemented 26.4 code passed a second comparison of 124 views each
on Low, Medium and High against unrestricted draws. Every pixel matched
in both colour and depth, including seam, axis, distortion and short
layer intervals. The unit suite also checks rolled eye planes. Separate real
Medium four-chunk and High eight-chunk flights each ran 820 motion frames.
Their maximum frame times were 17.80 and 19.54 ms.

## Seed previews and rapid world switches

A seed preview continued to compute its Ultra stage after the server
had a complete Atlas. The owner tick now retires a seed job as soon as
the Atlas finishes. The low bandwidth overview for joining a complete
server follows the opposite rule. Both follow world identity and cancel
only the future submitted for that job. The worker receives a fixed
height range, generator and random state from the owning thread.

The two biome API adapters now share the same sampling grid. The worker
checks cancellation at most 16 terrain queries apart, uses the same
pixel centres as before and reuses a noise biome within one quart cell.
The grass tint still depends on the exact block. All four encoded stages
on a 2,048 by 128 ring matched their original SHA-256 values. On this
pair of runs the Ultra biome queries took 752 and 246 ms respectively.
The Ultra heights alone still took about 26 to 27 seconds. Cancelling
an unnecessary stage matters much more than the biome saving here.

The first live handoff test failed because it still required a legacy
two-block sample interval on a full-resolution world. Its setup now
requests Full and checks both dimensions and a one-block interval.
The original Very High cancellation point, 15-second deadline, screenshot
and disconnect checks remain. A second world received the Current stage
in 964 ms on Fabric and 987 ms on NeoForge in the same process as the
discarded world. Both separate map tests logged preview cancellation
at or just before the client announced a complete Atlas, then saved
and disconnected normally.

## Rim generation and decorative relief

A wall column now computes its broken top and panel layout once. The
underside reuses materials along a strip, and an industrial element skips
height queries when no voxel of the prototype can intersect the chunk.
The mask comes from the same twelve designs as the blocks. It includes
recesses that carve air. Placement still writes in X, Y, Z order, removes
block entities, leaves terrain above the wall alone and projects only
into air.

A reference build of the old methods and the new implementation filled
1,026 pairs of 26.4 ProtoChunks with identical inputs. All 47,913,984
compared block states matched, including clamped heights, existing logs,
water, gaps in bedrock, negative longitudes and both sides of the ring.
The terrain callback count fell from 459 to 240. All 180 wall texture
mip chains retained the combined checksum `39c976c00b06e3f9`.

Median milliseconds for 64 ProtoChunks after five warm-ups, thirteen
alternating pairs with fixed synthetic height queries, excluding chunk
creation and other world generation, were as follows.

| Wall | Before | After |
| --- | ---: | ---: |
| Default engineered | 195.86 | 109.16 |
| Legacy clustered | 102.90 | 100.81 |
| Thick, heavily weathered strata | 385.93 | 203.78 |

Both native 26.4 map runs generated all 262,144 cells, passed the live
edit check and exited normally. Fresh world runs vary in actual tree
placement even between earlier builds. The controlled comparison above
uses identical input blocks for this reason.

## High tree crowns and decks (profile 23)

High used a continuous height field for trees. Tall crowns in the live
forest became pointed slopes outside it. A trial enabling Medium's split
logic at every High vertex missed most intervals. Format 11 stores those
samples at the odd X and odd Z blocks of each two-by-two footprint. A
second trial that preferred the highest nearby block widened the same
cones. Neither variant is used.

High now projects each captured interval over its own footprint, with
a separate grid bounded to 8,192 by 128. Adjacent ground vertices share
the same floor. The original ground, shoreline and texture resolutions
remain available, as do the existing distance fade and width commands.
The draw offsets follow the actual roof count, independently of ground
segments. The seam closes on the same captured block and the wall edge
keeps its own height. Missing intervals still look like solid terrain.

On the newly generated 2,048 by 128 forest at four chunks, the mesh grew
from 1,744,896 to 2,215,962 triangle-list vertices. On the older 16,384
by 256 world it grew from 13,959,168 to 14,834,784. These counts precede
indexing, range selection and culling. On the larger world the mean
of 124 GPU timer medians on High moved from 0.611 to 0.669 ms. All
372 comparisons of restricted draws against full colour and depth
buffers matched at all three quality settings. The live eight-chunk
High flight averaged 10.05 ms over 819 frames with a maximum of 18.88 ms.

Two new page tests initially selected Medium only in a test helper.
After the helper selected the same setting as each real adapter,
reconstructions matched for a mixed wall page and a short last page,
including across unpublished edits. A separate replay of 20 High and
20 Medium full versus sparse mesh pairs matched the draw offsets, page
keys and every packed byte. Both 26.4 loader suites passed 677 cases.

## Edits within a split surface

A changed upper interval used to force every roof page back through the
packer. The worker now compares the source column identities with the
displayed snapshot and expands each changed group to include rounding
and exposed sides. A page is retained only when all its contributing
columns also keep their exact start and end vertex offsets. This lets
an unchanged run resume after a change, while a shortened tail or a
different layer count gets new data. No staged buffer is mistaken for
the displayed one.

The two mixed-page tests initially expected the first pure roof page
to be dirty for an edit at the seam. The first roof was on the preceding
page with the wall. The tests now check the actual first and last pages,
the unchanged pure page and the full reconstructed byte stream. An
additional tint edit in the middle must preserve both ends and update
the interior even after a retained run.

Both sets of 20 High and 20 Medium replays reconstructed identical packed
pages. The High structure case dropped from 9,563,472 to 4,896,072
vertices across seven measured edits. Its median preparation time moved
from 65.45 to 38.63 ms. High seam edits moved from 32.65 to 33.88 ms,
and both Medium cases remained near 22 ms. These timings include
mesh construction, packing and page keys, excluding graphics upload.

## Scratch storage for a partly retained roof

When a page contains the last wall and the first few crowns, the worker
now keeps the exact crown prefix, its two neighbours and the ground
columns still needed for the edit. The remaining roof stays on the GPU.
If the upper intervals themselves change, the complete working grid
remains available to compute the new offsets.

For High seam edits the median Java heap allocation per patched mesh
fell from 12,950,904 to 5,798,912 bytes. Median time fell from 33.88 to
29.18 ms. The structure case still needed the full working grid on
most iterations and took 39.20 ms. All 40 paired reconstructions matched
again, with the same vertex counts as before compaction. Both loader
suites passed 678 cases each. The 820-frame High flight reached a
maximum of 23.33 ms. The first large live edit still changed enough
intervals to require 1,287,060 new vertices out of 14,853,012.

## Wall detail and the LOD command (profile 24)

The LOD command and renderer now share one rule for separate trees and
decks. Both Medium and High support the band. The command distinguishes
target sample and mesh spacing from the actual source spacing.

The four wall strips now keep a magnified block centre in focus. A
quarter-block texture varies across each face and the top, fading before
it goes subpixel. The shader still repeats U, clamps each strip separately
at each mip and uses the original mip coordinates at one texel per pixel
and above. No extra texture fetch is needed. The pointed stone forms at
X 897 and 888 on the short test ring coincide with generated industrial
supports. The Atlas still approximates their stepped sides with slopes.
Removing their heights would also remove real blocks.

On High at four chunks a fixed 62 by 68 wall patch at pixel (250, 235)
in the 1,280 by 720 handoff capture moved from 96.57 to 96.69 in mean
luma. The RMS difference between horizontal neighbours rose from 4.00
to 6.35. The opposite patch at (996, 300), 92 by 70, rose from 3.23 to
5.52. Live trees and clouds can move between captures.

In a separate A/B shader replay with a synthetic wall pattern, 48 views
of 2,048 by 1,536 matched every depth and coverage pixel. The mean of
the per-view GPU timer medians rose from 0.191 to 0.196 ms. The Medium
flight at four chunks recorded 820 motion frames, maximum 18.25 ms.
Both loader suites passed 679 cases each and both GPU sweeps passed.

## Repeated noise samples in dense seed previews

On the 2,048 by 128 forest, adjacent Very High and Ultra height queries
share corners of the same four-block noise cells. The compiled noise
adapters in 26.3 and 26.4 reuse up to eight vertical runs per sampler
during one dense preview. They match the actual sampler by identity,
both transformed horizontal coordinates, first Y, stride and count.
Only vanilla unshifted noise and the fixed blended noise qualify.
Ordinary terrain, scalar sampling, shifted functions and other workers
keep their existing paths. At most 64 tables of 8 by 512 floats can
exist, 1 MiB of sample data. The scope ends on completion or cancellation.
The older noise APIs do not use these compiled volume samplers.

In a 26.4 NeoForge test on a copied world the original Ultra heights took
26.93 s. Two repeats with scoped reuse took 13.66 and 13.55 s. Very High
took 3.51 and 3.33 s. The sparse Current and High stages skip the cache.
The four encoded previews matched all four original SHA-256 values each
time. These are worker timings for this ring and seed. Wider spacing on
a larger ring may skip reuse entirely. Both builds passed 682 cases.

## Avoiding repeated hashes of compiled noise graphs

The 26.3 and 26.4 terrain APIs use structural hashes to find a compiled
sampler. In a staged 26.4 preview, the aquifer went through that lookup
for every sampled column. Sampling showed repeated deep spline hashes
and temporary arrays. One RingWorld mapping now retains up to 32 actual
samplers by compiler and rewritten function identity. It only records
successful vanilla lookups. A new mapping gets a new directory.
Misses call the existing compiler outside the lock. The coordinate
rewrite stays in place if a replacement compiler skips this lookup.

On the same short ring Ultra heights took 11.35 s unprofiled and
11.78 s with CPU and allocation sampling. The four original encoded
hashes matched. The paired recordings, before both noise changes and
after both, estimated 2.61 GB and 0.81 GB of allocation on the preview
worker over all four stages. JFR allocation samples are estimates.
Neither recording selected heap statistics or forced collections.

Both versions passed the Medium-to-Small world-switch regression on
both loaders. Small Current arrived after 764 and 779 ms on 26.4
Fabric and NeoForge, and 876 and 866 ms on 26.3. The first standalone
26.3 Fabric launch omitted the Atlas UI activation flag and stayed on
the title screen. It was closed before a world opened. The repeated
run used both flags from Gradle and the unchanged JAR. The 26.3 suites
passed 673 cases per loader. The 26.4 suites passed 684 each.

## Delivering a preview to the render thread

The client inflated the compressed preview one byte at a time. The
worker now writes a complete row and the decoder reads exactly one
row at a time, keeping the original v1 big-endian height and RGB bytes.
The public constructor still protects caller-owned arrays. Decoded and
interpolated arrays stay private without a second copy. The decoder
rejects extra compressed bytes after a valid frame, a case that
previously passed, as well as truncation and damaged checksums.

In seven measured pairs after two warm-ups, a patterned 4,096 by 64
preview took 281.0 then 86.3 ms to encode, and 151.7 then 3.19 ms to
decode. Median decode allocation dropped from 3,146,648 to 1,601,984
bytes. Current at 512 by 16 took 5.26 then 0.51 ms to decode.
All four patterned sizes and a full-size random input produced byte-
identical compressed output. In-game the original four hashes matched
again. Both 26.4 builds passed 686 tests.

## Using time between ticks for fresh generation

A server could have several finished chunks waiting for the end of the
next tick while their request slots stayed occupied. During active
pregeneration the Overworld can now consume those results and refill
their slots just before the server would park. This runs on the server
thread, only at the outer tick wait, after vanilla has polled its tasks.
The hook leaves nested waits, pending server work, pauses, shutdown,
fixed rate one and automatic slowdowns alone. It never waits on an
unfinished chunk. The 64-task chunk queue check still runs before each
submission. Completion and checkpoint transitions stay at tick end.

The normal capture and every idle pass share one counter and one soft
2 ms allowance. Player loads keep first claim on a slot. The cap remains
four chunks per tick even at eight requests. Time spent asleep costs
nothing, but the next idle pass is charged for all earlier work including
ticket maintenance. The first idle pass needs 6 ms left and submissions
stop inside a 4 ms reserve. An indivisible operation can still overrun.
The existing optional capture log now records idle counts, longest pass
and deadline overruns, including a partial window on shutdown.

### Fresh 2,048 by 128 ring

On a dedicated 26.4 NeoForge server with 4 GiB maximum heap, automatic
rate, no players and seed `-2162056627494116761`, each run created a new
world, waited for the server ready message, polled once a second until
the completed checkpoint, then flushed, stopped and checked the file.
These are unprofiled runs. The generation interval includes the first
reported completion, so allow about a second of sampling uncertainty.

| Median of three | Before, review 53 | After, review 56 |
| --- | ---: | ---: |
| Ready through completion | 34.13 s | 24.78 s |
| 1,024 chunks divided by that interval | 30.0/s | 41.3/s |
| Process launch through clean exit | 50.02 s | 38.77 s |

Generation times were 35.156, 34.125 and 34.000 seconds, then 24.813,
24.781 and 23.828. The median fell 27.4%. Of the 3,072 new captures,
2,587 used idle time. No recorded idle pass missed the next tick.
The maximum idle operation was 17.11 ms including ticket work. No
normal tick reached the 100 ms diagnostic threshold before the explicit
flush. A repeat that tested for a completely empty server queue between
ticket submissions took a median 32.09 seconds. The first ticket can
enqueue server work itself. The per-ticket backlog limit and clock
check retained the speedup without relaxing the chunk queue limit.

All six worlds reopened offline with 1,024 full lit chunks and 262,144
present format-11 cells each. Biome grids and structure start key sets
matched at every coordinate. Instrumented copies separately hashed
262,144 column heights and 100,663,296 block state IDs immediately
after the terrain pass and matched all 1,024 chunks. Decoration varied
even between unchanged controls, including tree placement. This does
not establish byte identity of final worlds or a player FPS gain.

A separate command run held steady while paused, changed rate through
1, 2, 4, 8 and automatic, then stopped partway at fixed two. The file
and the first status on reopen both contained 111,872 cells. The new
session was automatic and completed all 262,144 cells. Both 26.4
loader builds passed 688 tests. The first attempt to start the earlier
review-55 lifecycle script omitted a positional profiling argument and
exited before starting Java. Its corrected run also passed.

## Region scans and the slow-disk save failure

On a second local volume using parity storage, review 53 finished the
16,384-chunk ring's Atlas after 1,299.843 s. The following explicit
`save-all flush` hit the normal 60 s watchdog. Every Atlas sample was
present, but offline inspection found only 16,084 fully lit chunks.
The last region column held 124 missing and 176 unfinished chunks.
A smaller reproduction on that drive finished the Atlas after 71.734 s
and hit the same watchdog with 10 of 1,024 chunks still incomplete.
Both failures and their crash reports are retained. The earlier medium
test driver queued stop when its observation window ran out after 35 s.
The smaller reproduction waited through the watchdog without queuing stop.
Neither test generated a successful flush or an orderly server shutdown.

### Two different waits

During generation the medium control had 30 long stalls at regular
intervals. Three samples of the waiting threads showed terrain workers
in `IOWorker.isOldChunkAround`, region scanning tasks waiting for
individual reads and the storage worker inside a file write. A scan
fetches the two age fields from 1,024 chunk records. Joining each read
before issuing the next let a synchronous region write get in between.
The original area cache, classifier, executor and storage queue now
serve a sliding window of up to 16 reads. Each visitor belongs to one
position. One background task owns the bit set and collects results in
coordinate order. Only the RingWorld Overworld's vanilla chunk store
opts in. A real region with current, old and blending data matched the
vanilla lookup at all 1,024 positions after reopen. Unit cases also
cover reversed completions and thrown or asynchronously failed reads.

At final save the server instead had to wait for outstanding writes.
An active-write count of 128 is a limit on ordinary work. It says
nothing about how much older terrain is still waiting for that work.
In one measurement 515 pending holders coincided with over 5,700
unload callbacks. Many callbacks can refer to the same holder or
be obsolete. The reused counter alone was also too aggressive on a
fast disk where brief spikes are routine.

The new gate checks for at least 96 active writes together with an
unload pressure score of at least 384. For this gate alone, add the
number of scheduled drops to the larger of the pending holder count
and the callback count divided by eight. The callback weight bounds
old tasks without treating every callback as a distinct write.
The ordinary cleanup budgets still use the full unweighted queue.
While the gate is closed a running, incomplete job holds its existing
bounded requests. Closing all of them at once repeatedly evicted and
regenerated the surrounding terrain. Player captures retain priority.
Pausing, cancellation, completion and teardown drain as before.
No new tickets, changes to world data, relaxed write policy or
watchdog changes are involved.

### Comparing the alternatives

These are individual exploratory runs on the slower volume. Every
successful row includes checked game files for all 1,024 chunks. The
first two columns measure ready to reported completion and the
following explicit flush. Total also includes start and normal exit.

| Experiment | Generation | Flush | Total |
| --- | ---: | ---: | ---: |
| Original review 53 | 71.73 s | Watchdog | Failed |
| Stop new loads at 128 writes | 159.67 s | 7.03 s | 182.41 s |
| Also check 384 queued drops and callbacks | 157.78 s | 4.02 s | 176.61 s |
| Hold leases and wait at 768 drops and callbacks | 130.14 s | 7.03 s | 151.91 s |
| Hold leases and wait at 512 pending holders plus drops | 108.97 s | 22.05 s | 146.88 s |
| Four-column traversal with the 768 callback gate | 145.72 s | 23.03 s | 183.59 s |
| Four-column traversal with the two pressure signals | 118.34 s | 17.05 s | 150.00 s |

The shortest generation time alone left more work for the explicit
flush. The selected combination keeps both a holder and a callback
bound and improves locality on faster storage. This protects the
measured case. An explicit flush still has to wait on the underlying
device, including unrelated writes.

## Request locality and shared noise samples

Automatic jobs visit nearby rows in bands four chunks long. The direction
alternates at each row and each band, which reduces travel between
successive requests. Every coordinate keeps its original X-major index.
On reopen, scan from the start of the first band containing a gap and
skip every already captured chunk. Jobs started at fixed one retain
the original serial order. Rate changes leave the job's cursor and
leases intact. Tests include rectangular worlds, split rim chunks,
one to three columns in a final band, holes in reversed rows, completion
during traversal, independent retries and a fully complete journal.

With the same 1,024-chunk SSD workload, a single-column alternating pass
took 23.797 s. Four-column tests took 21.828, 23.093 and 21.813 s before
combining with the final pressure policy and noise change. Review 56
had taken a median 24.781 s.

The volume sampler used by 26.3 and 26.4 can share immutable boundary
columns for aligned 5 by 49 by 5 volumes. The table belongs to a compiled
vanilla Perlin or fixed blended sampler and has 384 slots. Source edges
select a candidate slot. Mapped X and Z and the vertical origin must
match exactly. Collisions resample and a per-slot release/acquire
publication prevents partially written values. Generic, shifted and
replacement functions, other shapes, scalar calls, previews and the
experimental Nether keep their existing paths. Earlier versions do
not use this volume API.

In an isolated test over 256 chunks, five rounds and widths 8, 16 and
32 chunks, scalar Perlin medians of 88–90 ms fell to 58–59 ms.
Blended medians of 278–281 ms fell to 184–188 ms. All six output
hashes matched. The tradeoff was roughly 0.47 MiB of additional short
lived allocation per 256 chunks per sampler. These are isolated costs.
They exclude lighting, decorations, saving and other work.

### Combined build, review 58

On 26.4 NeoForge the same three fresh SSD runs took 22.000, 21.938
and 21.875 seconds. The median fell from 34.125 seconds in review 53
to 21.938 seconds, a 35.7% reduction. Effective throughput rose from
30.0 to 46.7 chunks per second. The launch-to-exit median fell from
50.016 to 37.828 seconds. These are measurements of the combination.
The isolated noise result did not translate into a measurable further
saving over the nearby traversal alone in this small test.

The server used idle time for 2,311 of 3,072 captures. No idle overrun
or pre-flush tick at the 100 ms diagnostic threshold was recorded.
The longest idle pass took 14.63 ms. Offline checks found all 1,024
full, lit chunks in each world, matching biomes and structure start keys.
The instrumented comparison again matched all 262,144 column heights
and 100,663,296 block state IDs before decoration. Its combined digest
was `bf63cbcadd4d80e8d46cd869d387099c5e549ca9f4f85a0257124c7cd5f15cb7`.
The pause and live rate test stopped partway at fixed two, recovered
exactly 120,064 saved cells in automatic mode and finished all 262,144.
Both 26.4 loaders passed 701 tests. The 26 source checks also passed.

### Medium world and save verification

A separate 16,384 by 256 ring used the same seed, JVM, synchronous
writes, automatic rate and server settings as the small runs. The
SSD comparison is one fresh run per build. The generation interval
includes delivery of the completed Atlas status. The process interval
includes startup, explicit flush and normal shutdown.

| SSD measure | Review 53 | Review 58 |
| --- | ---: | ---: |
| Generation | 468.828 s | 269.484 s |
| Full chunks per second | 34.95 | 60.80 |
| Explicit flush | 1.016 s | 1.016 s |
| Launch to clean exit | 482.563 s | 283.218 s |

Generation took 42.5% less time and the full process took 41.3% less
time. Review 58 used idle periods for 13,776 captures. No idle overrun
or pre-flush tick above the 100 ms diagnostic threshold was observed
on the revised SSD run. The longest idle pass took 16.47 ms.

On the slow parity drive review 58 took 1,645.906 s for the Atlas,
24.109 s for the explicit flush and 1,691.922 s from launch to clean
exit. The Atlas itself took about 5 min 46 s longer than the failed
control. The disk pressure condition held on 27,906 ticks. There were
five pre-flush ticks of 300–448 ms at scheduled autosaves. No idle
overrun was recorded. The 68 region scans took a median 44.0 ms and a
maximum 198.1 ms. The longest repeated progress reading fell from
32 polling intervals to 16. These figures do not guarantee that any
drive can flush all pending work within 60 s.

All three successful saves contained 4,194,304 present Atlas cells
and 16,384 full, lit chunks. The decoded biome grids and structure
start key sets agreed across the two SSD worlds and revised parity
world. The coordinate-ordered SHA-256 digests were
`1fba22aaa658aa2be318f7b389642ac10fed3a5e7f84fdf4c6a21da7712b2de2`
and `1dc43d6305f4f1b4f10388ac7b6b0d27d0ca4f0364dd6670cc0b372e15298ba2`.

### Development matrix at `131b4b9`

The paired development builds passed 8,190 tests across 12 combinations.
Each JAR also passed an isolated OpenGL comparison with 377 views,
including render distances 2 through 32. The 4,524 scanned views had no
detected gaps within the test region. This is a geometric check with a
fixed driver and scene, independent of in-game visual review.

Each loader also generated a new 2,048 by 128 ring. The times below
are the headless server's own reported elapsed time, one world per
combination. They exclude startup and shutdown. The large SSD
comparison above used a separate packaged server and status polling.

| Minecraft | Tests per loader | Fabric | NeoForge |
| --- | ---: | ---: | ---: |
| 26.1 | 676 | 36.805 s | 35.593 s |
| 26.1.1 | 676 | 36.632 s | 35.495 s |
| 26.1.2 | 676 | 35.442 s | 36.222 s |
| 26.2 | 676 | 34.909 s | 34.909 s |
| 26.3 | 690 | 24.240 s | 24.703 s |
| 26.4 | 701 | 22.867 s | 22.266 s |

All 12 reported complete Atlas identity, 262,144 cells, 1,024 chunks,
12 region lookups, idle captures and at most four captures per tick.
A separate offline check of each Atlas SHA-256 and all 12,288 on-disk
positions found full, lit chunks at every coordinate. These are development
checks on the local prototype. They do not qualify a replacement release.

The Python suite ran 529 cases, with four skipped and no failures.
On 26.4, both muted clients completed a 12-chunk projection run at
noon, dusk, in rain and at night, with 12 screenshots apiece.
Additional NeoForge flights at four chunks and at 32 chunks with
improved fog on and off each produced four crossing and rim captures.
At four chunks the simplified crowns are still visibly coarser at the
transition. The first 32-chunk flight on parity storage also took about
two minutes to save the Overworld at exit. The new gate controls
speculative Atlas generation. It cannot accelerate every vanilla
player load or synchronous save. No release uploads were performed.

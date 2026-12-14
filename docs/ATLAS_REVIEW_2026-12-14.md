# Atlas development review, 14 December 2026

This work is on the local Nether prototype branch. Measurements come from
one Windows desktop with Java 25. Release qualification is separate.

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
The first and last segment are neighbors. Every rim and split layer is
evaluated on each geometry rebuild. The worker emits only the remaining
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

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

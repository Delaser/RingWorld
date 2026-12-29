# Atlas detail under a texture limit

Keep **Medium** for the initial selection, reset and disconnect. High remains
available through the map and `/ringworld lod`. The client does not know
whether extra geometric detail will pay for itself from the GPU's texture
limit alone. [Native observations](ATLAS_DEFAULT_349.md) cover the visible
result and frame timing.

## What was measured

The same 42 shared Atlas, surface, geometry and profile class files were
byte-identical in the eight 26.x comparison JARs from `630662ed`. The
CPU comparison used the 26.4 Fabric JAR, Java 25 with two active processors,
G1 and a 2 GiB heap. It compared the original worker, the corrected texture
filter and then the three-row shading pass. The test read completed RWAT11
saves without opening the worlds for play.

For each layout, both Medium and High ran against limits of 4,096, 8,192,
16,384 and 32,768 pixels. The profile gave the same texture dimensions and
grid vertex budget at eight and 24 chunks. Camera distance still affects the
handoff to real terrain. The lower limits simulate device capabilities on
this machine. They do not measure a second physical GPU.

These counts use the 32,768 limit. Mesh counts include walls and separated
terrain layers before GPU page packing. The vertex counts vary with terrain.

| Ring | Medium texture | High texture | Medium vertices | High vertices |
| --- | --- | --- | ---: | ---: |
| 2,048 × 128 | 2,048 × 128 | 2,048 × 128 | 223,692 | 2,026,104 |
| 2,048 × 416 | 2,048 × 416 | 2,048 × 416 | 586,572 | 2,252,514 |
| 16,384 × 256 | 16,384 × 256 | 16,384 × 256 | 2,442,918 | 15,807,252 |
| 32,768 × 512 | 16,384 × 512 | 32,768 × 512 | 10,340,616 | 17,268,144 |

High can increase height detail even where the texture sizes match. On Large
at a 16,384 limit, both settings use 16,384 × 512 pixels. The higher setting
cannot supply the extra horizontal texels it can use on a 32,768 device.

## Lighting and water

On a complete one-block grid, the previous High sampler only saw the middle
of a reduced texel. At eight blocks per pixel, a lamp placed at any of the
other six positions disappeared. Medium and Low already averaged the
footprint. The new High path uses the same colour and exposed-light rule,
preserving the centre height. It does not change incomplete previews.

The saved Large ring had 55,036 footprints containing light at the 4,096
limit. Of these, 17,980 had no light in the central pair. This counts source
footprints, not visible screen pixels or individual lamps. In a separate
flat control, one wet, lit block was moved across the last texel at the seam.
The original High detected 2/2, 2/4 and 2/8 positions. The corrected High
detected 2/2, 4/4 and 8/8. No adjacent texel changed. Incremental updates,
rebuilding and removing the light matched.

## Memory and update costs

A completed texture needs only three rows of heights for slope lighting.
At 32,768 × 512 that reduces temporary heights from 64 MiB to 384 KiB.
The output pixel array, GPU images and terrain mesh still have their full
dimensions. The progressive placeholder retains its full gap-filling grid.
The corrected filter and the three-row implementation gave identical pixel
digests on all 32 initial builds and all 32 edited builds. Each edit switched
24 light values covering the seam, the middle and both width edges.

The following numbers are per-thread Java allocations for High during a
single full surface preparation and height fingerprint on the Large source.
They exclude mesh construction, native staging and graphics memory. The
integral strip filter also removes the old per-texel sample objects at
reduced sizes.

| Device limit | Original | Filter and three rows |
| ---: | ---: | ---: |
| 4,096 | 112.00 MiB | 8.05 MiB |
| 8,192 | 224.00 MiB | 16.09 MiB |
| 16,384 | 448.00 MiB | 32.19 MiB |
| 32,768 | 128.00 MiB | 64.38 MiB |

At 2 GiB, the Large source exceeded the incremental retention limit on
both settings at every tested cap. Edits triggered full pixel rebuilds.
A generous texture limit alone would therefore be a poor reason to enable
High on a small heap. The existing retention limits and manual choices stand.

## Medium on smaller texture limits

For Medium where each texel covers a whole strip wider than two blocks,
the worker now samples the required centre height from the two-block
height grid and resolves the original materials directly. This avoids
creating an intermediate sample object per texel. For a Large source at
the 8,192 limit, preparation allocated 64.71 MiB instead of 256.71 MiB with
the row change alone. At 4,096 the corresponding values were 56.72 and
152.72 MiB. The initial and edited pixel digests matched across all 32 cases
in a separate run using the earlier 2,048 × 416 control for the wide ring.
The unit reference includes odd and even strip widths and samples the
original bilinear height function at the seam and both rims.

## In-game texture check

A disposable test mod limited the Atlas texture to 4,096 pixels on a GTX
1080 Ti with a physical limit of 32,768. Two 26.4.1 Fabric clients ran
sequentially with a 4 GiB heap, High, 24 chunks and independent copies of
the same fully generated 16,384 × 256 save. The test read the completed
4,096 × 256 texture on the worker before upload. For each pixel it checked
whether any of the four underlying light values was nonzero.

| Capture | Lit source footprints | Missing on original | Missing on corrected |
| --- | ---: | ---: | ---: |
| Initial revision 3,172 | 34,688 | 4,747 | 0 |
| Rejoin after surface edits | 34,982 | 4,768 | 0 |

Neither build produced a lit texel over an unlit footprint. The 27 edited
footprints were lit on rejoin. Both clients saved and exited normally.
These are pre-upload counts and do not measure screen brightness after
fog and perspective. The comparison used the 26.4 Fabric artifacts from
`630662ed` and `66cee493` with the same test mod. The subsequent
Medium-only optimisation and mesh batching were tested separately.

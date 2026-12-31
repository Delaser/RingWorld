# Nether terrain visibility on Fabric 26.3

[Issue #374](https://github.com/Delaser/RingWorld/issues/374) describes a
Nether that looks empty. **RingWorld 1.6.0 with Sodium 0.9.4 reproduced
persistent missing terrain.** The player could see entities and return through
the portal. The same saved blocks rendered with the stock renderer. The
reporter's mod list is unknown, so this combination establishes one cause of
the symptom. The change is in development source and the public 1.6.0 JAR
remains unchanged.

## Reproduce the affected view

1. Use Minecraft 26.3, Fabric Loader 0.20.1, Fabric API 0.170.0+26.3 and
   RingWorld 1.6.0. Add Sodium 0.9.4+mc26.3 with no shader pack. The Windows
   check used Java 25, OpenGL on a GTX 1080 Ti with driver 560.94,
   1280 × 720, render distance 16 and simulation distance 5. Mute each
   disposable profile before launch and verify master volume stays at zero.
2. Create a Creative world with seed `-83511895`, circumference 2,048,
   width 128, wall height 160 and Atlas pregeneration enabled. Enable the
   Nether torus and confirm the server attaches a 2,048 × 1,024 Nether.
3. Build a portal facing along Z. Its two lower interior blocks are
   `(32, 115, -32)` and `(33, 115, -32)`. Enter from `(32.5, 115, -31.5)`.
   The reference exit is `(1027.5, 96, 4.5)`. The client can display the
   same location at X = −1020.5. Let the view settle, turn around and return.
   Repeat the trip, save and exit. Make a separate copy for each comparison.
4. On each copy step clear of the portal, then enter again. Measure client
   ticks from arrival in the Nether. At tick 65 face yaw 130°, pitch 18°.
   Capture the stationary view at ticks 105 and 165. After the second
   capture turn to yaw −55°, pitch −17° and capture again at tick 215.
   Hide the HUD. Return to the Overworld, save and exit.

## Check the result

Compare all 17 × 17 columns around the exit, Y = 0 through 127. Compare
client and server block states in the same order, wrapping X and Z on the
marked torus. Read the corresponding stopped region files independently.
There were 36,992 positions, including 32,390 netherrack, 1,707 bedrock,
1,050 lava, 533 air and six portal blocks. In the failing replay the client
agreed with the server and had 1,057 chunks loaded at tick 210. Terrain
was still missing after the turn.

Run the [portal frame check](TERRAIN_FRAME_CHECKS.md#nether-arrival) on
`late105.png`, `late165.png` and `reverse.png` with the installed JARs.
Use a fresh receipt per run. Review the images as well as the measured
detail. A surviving portal edge, a positive chunk query or a completed trip
alone cannot establish visibility.

| RingWorld on the same saved world | Renderer | Settled views with terrain |
| --- | --- | --- |
| Published 1.6.0 | Stock | 3/3 |
| Published 1.6.0 | Sodium 0.9.4 | 0/3 |
| 1.6.0 with only the pipeline scheduling change | Sodium 0.9.4 | 0/3 |
| Same diagnostic build plus the Overworld-only vertex guard | Sodium 0.9.4 | 3/3 |
| Merged source at `7bf36719` | Sodium 0.9.4 | 3/3 |
| Merged source at `7bf36719` | Stock | 3/3 |

At the same 1,057 loaded chunks, the three images from the public Sodium
replay showed detail in 10, 13 and 31 of 144 tiles. The merged build
showed detail in 82, 84 and 117 with Sodium and 92, 89 and 122 with
stock rendering. All six images showed the obsidian frame and surrounding
netherrack. Both profiles returned to the Overworld and saved. They used
the same development JAR built from `7bf36719`, with SHA-256
`f6c360bb791b2765add5a8e2d57d569ff2c1b0406aaf0e85295a663900583e29`.
Repeat both profiles against the eventual release candidate.

## Repeat on the integrated Ultra source

Independent copies on Fabric 26.3 reproduced the failed 1.6.0 Sodium
control. Both renderers showed the obsidian frame and surrounding
netherrack on `a962efc6`. The table lists tiles with distributed detail
out of 144. The three numbers follow the two stationary views and the turn.

| Build | Renderer | Chunks at tick 210 | Detailed tiles | Visible views |
| --- | --- | ---: | --- | ---: |
| Published 1.6.0 | Sodium 0.9.4 | 1,057 | 14, 18, 26 | 0/3 |
| `a962efc6` | Sodium 0.9.4 | 1,057 | 83, 86, 118 | 3/3 |
| `a962efc6` | Stock | 1,054 | 89, 82, 114 | 3/3 |

Each client matched its server at all 36,992 positions. The three
clients returned through the portal, saved and exited. The same saved
categories were present in each copy. Both positive checks used JAR
SHA-256 `3fe0bc8cead6d5ffd0faf01c5bba7190f1a753d867f672862317c65b1729a4f9`.

## What changed

The two diagnostic packages differ only in `SodiumTerrainShaders.class`.
Restricting the first layout check from `!= 0` to `== 1` restored terrain.
In 1.6.0 the vertex shader sent the marked Nether through the Overworld
projection and Atlas transition. The Nether has no Atlas to replace the
live terrain. [The full fix](https://github.com/Delaser/RingWorld/commit/3182ee4f790f078fe835dbe26eb250643603fc7c)
uses `ring_torus_local` on layout 2 and leaves the distance values negative.
Sodium keeps its native fog and coverage. Only layout 1 computes the
Overworld projection and handoff distances.

A separate Windows trace on 26.3 ended with `0xc0000005` while the old
pipeline worker compiled the `minecraft:post/box_blur` fragment shader.
Changing only `PipelineCacheMixin` let the same shader complete on the
render thread. The missing terrain persisted in that control. The 26.4
client does not register that mixin. A separate 26.4 Fabric Vulkan startup exit
remains unattributed. Replaying the same product and probe with the same
54 save files reached gameplay and saved normally.

## Earlier stock control

Seed 297 and the portal near `(384, 115, 0)` produced brief fog at arrival
on stock Fabric. One run had 25 loaded chunks at tick 20 and showed terrain
and lava by tick 65 with 114 chunks. The exit near `(1032, 89, 37)` and
the saved counts belong to that separate fixture. A fresh NeoForge 26.3
world and its reopened copy also matched its counts. Exclude native exits
from visibility comparisons.

For another affected profile, record the game, loader, renderer, mod and
shader versions, seed, dimensions, portal coordinates, screenshots after
settling and turning, and client log. Keep the original save untouched.

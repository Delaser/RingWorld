# Checking Nether visibility on 26.3

[Issue #374](https://github.com/Delaser/RingWorld/issues/374) reports a
clear Nether on Fabric with RingWorld 1.6.0. We could reproduce a short
fog-only view during arrival. We could not reproduce a Nether that
remained empty. Leave the issue open for a report with a seed, ring
dimensions, mod list, screenshot and client log.

## Reproduction on a clean profile

1. Create a 2,048 × 128 ring with seed 297. Check that the Nether is a
   2,048 × 1,024 torus. Keep both worlds on the same seed.
2. Enter a lit portal near (384, 115, 0). Watch the first frames after
   the loading screen, the view after terrain arrives and the reverse
   angle. Record the actual exit and the chunk count.
3. At the exit, compare block states client-side and server-side over
   the same 17 × 17 columns at heights 0 through 127. Check again once
   the view has settled. Use periodic coordinates to compare positions.
4. Go back through the portal, stop, and compare the saved regions.
   Reopen a copy, walk clear of the portal, then enter again. Keep the
   original for a separate upgrade control.

## Observations

In the marked world the exit was at (1032, 89, 37). The client also
represented that longitude as −1016. The 36,992 sampled positions
contained 17,561 air blocks, 1,150 lava blocks and six portal blocks.
The other 18,275 positions included 14,332 netherrack and 1,727
bedrock blocks. The two live block-state checks agreed between client and server.
Counts by category agreed with the stopped save.

One 1.6.0 replay exited during arrival without a Minecraft crash report.
Repeating it from the original copy completed the trip and save. The
isolated exit remains unexplained. It supplied no successful client
or disk comparison and is excluded from the counts above.

Fabric checks included published 1.6.0, the main branch before these
changes and the development build. A fresh NeoForge 26.3.0.7-beta
world and its reopened copy on 26.3.0.119 matched the same counts.
The first used the pinned test range. The second used the ordinary
release range. Only the loader metadata differed between those JARs.

A fresh Fabric 26.3 run showed only fog and portal effects briefly after
the loading screen. At tick 20 the client had 25 loaded chunks. By tick
65 it had 114 and the forward view included terrain and lava. A separate
control without RingWorld generated a new Nether exit at (1028, 99, 27).
It had 25 chunks at tick 20 and 119 at tick 65. The exit and view
differed, so these numbers describe arrival timing only. A second
control without RingWorld used a copy of the saved terrain and the same
exit as the ring. It loaded 90 chunks by tick 20.

A block-presence query alone is insufficient during arrival. An empty
fallback chunk can still produce a positive result. Check the actual
blocks, the rendered image, the loaded chunk count and the saved region
together. These tests do not rule out a problem on a different save or
with a different renderer.

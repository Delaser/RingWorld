# World exit with asynchronous chunk loading (#339)

[Issue #339](https://github.com/Delaser/RingWorld/issues/339) reports repeated waits for 2,115 Overworld chunks. The original version list and save were unavailable. The following reproduction establishes a cause on one tested setup. A single wait line can also accompany a successful save.

## Reproduction on 26.4 Fabric

Use a disposable 2,048 Ã— 128 ring, seed 297, default Atlas generation, Fabric Loader 0.20.1, Fabric API 0.169.3+26.4, Java 25.0.4.1 and [C2ME 0.4.2-alpha.0.159+26.4](https://modrinth.com/mod/c2me-fabric/version/2OBXCS1e) with its default settings. These are development tests based on `77a9a99`. Keep the synchronized chunk writes and normal watchdog. The dedicated server used a 4 GiB maximum heap. The integrated test used the development client's default heap (8,160 MiB maximum measured on the active-generation probe).

1. Save a partially generated world. Resume a copy through 262,144 cells and keep both checkpoints.
2. Open a copy of the complete world in single-player near the X seam. Use the production projection fixture at 24 chunks, wait for the captures and let Minecraft exit. Time the interval from server stop through final save and check the process exit independently of the capture result. Reopen that stopped save at 32 chunks.
3. Repeat from the original completed copy without C2ME. Also request a normal stop during generation on copies of the partial world. Check the generation status on the server thread immediately before stopping.
4. On a dedicated server force-load the chunks at (0, 0) and (2047, 0). Place gold at (0, 145, 0), diamond at (2047, 145, 0) and glowstone at (1, 100, 0). Allow the light update to publish, release the forced chunks, stop and reopen. Read gold at X=2048 and diamond at X=âˆ’1. Check glowstone, adjacent Atlas light and the stopped region headers. Repeat without C2ME.
5. For a persistent plateau, compare thread dumps and ticket owners across time. Distinguish an idle scheduler from pending region writes. Keep heap dumps private.

## What failed

Both the published 1.5 Fabric JAR and the pre-fix development build hit a light notification mixin conflict on this setup. Moving that hook exposed a second conflict in the region scan scheduler. The shutdown reproduction below was possible only after fixing both startup conflicts.

| 24-chunk integrated test | Observation |
| --- | --- |
| Startup fixes alone | 5,577 became 713 and stayed there for over 90 seconds. The scheduler still had 785 ticket keys for 713 distinct ring chunks, including 72 outside the ring. |
| Also retain each distance tracker's topology | 5,371 became 126 and stayed there for over a minute. All 67 remaining managed ticket keys were at X=âˆ’6 through âˆ’1. |
| Also normalize direct ticket store access | One wait for 5,329 chunks. The server and storage workers finished in about five seconds. |

Both stalled probes were terminated after diagnosis. The server was waiting for unloads, the workers were idle and the vanilla active ticket maps were empty. A distance update could use different neighbours when removing a source outside the regular update pass. Direct ticket callers could also bypass chunk-manager coordinate wrapping. The scheduler could retain a raw key even though its holder referred to the same chunk as a wrapped key.

## Shared changes

- Bind the ticket store to its dimension's saved geometry. Add, remove and query packed keys in the same coordinate system. Preserve the invalid-position sentinel and ordinary dimensions. The toroidal Nether wraps both axes.
- Keep the topology on each distance tracker between updates. A nested nonperiodic update must not inherit another dimension's ring.
- Observe block-light notifications at the published light map. Deliver the original notification, then send distinct column coordinates to the server thread in one batch per publication. No live chunk is passed to the lighting worker.
- Limit batched old-chunk reads to the vanilla scan supplier. A replacement scheduler keeps its own implementation. If that optional supplier disappears, the normal scan runs.

The changes introduce no mod detection, scheduler overrides, ticket clearing or timeout changes. The existing optional C2ME adapters are unchanged.

## Verification on the repaired build

The 26.4 Fabric development JAR used on the dedicated server had SHA-256 `aae8617f8eb9c23eb063748c286322d557bd31d8cb8e4bfe260cf4108a10e311`. The client used the matching development source.

- At 32 chunks the reopened world logged a single wait for 7,921 chunks and all storage workers exited in about 15 seconds. Both integrated saves contained all 262,144 cells and 1,024 interior chunks. The 24-chunk control without C2ME took about 85 seconds to reach the last dimension's save on the test disk. Its worker was writing region files and the writes progressed. These timings describe individual runs.
- On the dedicated server the complete-world first stop and reopen took 1.26 and 1.47 seconds with C2ME, 1.28 and 1.00 seconds without. All four decompressed Atlas files matched byte for byte. All three blocks survived both reopens. The light levels at X=0, 1 and 2 were 14, 15 and 14.
- During dedicated pregeneration with C2ME, shutdown took 1.67 seconds and saved 52,224 cells. Reopening loaded 52,224 and progressed to 60,416 before another clean stop in 2.81 seconds. Each stop logged one wait for 598 chunks.
- A separate 24-chunk client probe requested normal shutdown 100 ticks after player setup while the server reported active generation. With C2ME it loaded 52,224 cells, waited once for 2,270 chunks and saved 76,800. The next session loaded all 76,800, waited once for 2,906 chunks and saved 87,040. Storage workers finished about eight and five seconds after server stop. This probe did not run the screenshot checks.
- The 24-chunk active control without C2ME loaded the same 52,224-cell checkpoint and exited normally with 85,504 cells. Different amounts of work can finish between the stop request and the checkpoint.

## Dedicated Fabric coverage across 26.x

Each row uses a fresh world and two normal stops with Atlas generation running. The first stored count matched the next startup log exactly. The second stopped save had more cells. All populated Overworld region entries had X in `[0, 128)`. Ignore zero-length region files, which contain no chunk entries. Times measure the interval from the stop command to process exit on this host.

| Minecraft | C2ME | Fabric API | Cells at first stop | Cells at second stop | Stop times (s) |
| --- | --- | --- | ---: | ---: | --- |
| 26.1 | 0.3.7+alpha.0.61+26.1 | 0.145.1+26.1 | 36,864 | 45,056 | 1.83 / 1.75 |
| 26.1.1 | 0.3.7+alpha.0.63+26.1.1 | 0.145.4+26.1.1 | 38,144 | 47,104 | 1.44 / 1.72 |
| 26.1.2 | 0.4.0-alpha.0.78+26.1.2 | 0.155.2+26.1.2 | 37,120 | 43,264 | 2.02 / 1.41 |
| 26.2 | 0.4.2-alpha.0.73+26.2 | 0.158.0+26.2 | 40,960 | 49,408 | 1.58 / 2.44 |
| 26.3 | 0.4.2-alpha.0.126+26.3 | 0.160.5+26.3 | 52,224 | 58,624 | 1.56 / 3.08 |
| 26.4 | 0.4.2-alpha.0.159+26.4 | 0.169.3+26.4 | 52,224 | 60,416 | 1.67 / 2.81 |

Fabric and NeoForge builds passed on each of the six versions. Each loader ran 681 tests per version on 26.1 through 26.2, 695 on 26.3 and 706 on 26.4. The five added cases cover direct ticket identities, tracker scope and lighting batches. All 26 source-parity checks passed.

Single-player coverage here is limited to 26.4 Fabric. The dedicated tests used Fabric Loader 0.20.1 throughout. These checks do not establish C2ME compatibility on NeoForge, certify other modpacks or replace release qualification.

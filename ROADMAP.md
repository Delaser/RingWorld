# RingWorld roadmap

**29 December 2026 · Current release 1.6.0 · Next target 1.6.1**

The next update focuses on long journeys, moving structures and multiplayer.
The table tracks source integration. Players should wait for a published
build before relying on these fixes in an existing world.

## Priority 1 · Ship 1.6.1

| Minecraft | Source | What changes |
| --- | --- | --- |
| 26.1 through 26.4.1 | [Main](https://github.com/Delaser/RingWorld/tree/main) | Coordinate resets on long trips, vehicle and train interactions, renderer tracking and 26.4.1 support using the 26.4 pair of JARs. |
| 1.21.1 | [Backport #371](https://github.com/Delaser/RingWorld/pull/371) | The same seam fixes plus the [Aeronautics and Sable assembly repair](https://github.com/Delaser/RingWorld/issues/366). |
| 1.20.1 | [Backport #372](https://github.com/Delaser/RingWorld/pull/372) | The same seam fixes for Fabric, Forge and early NeoForge, including support for separate moving-structure storage. |

**For players affected by [#366](https://github.com/Delaser/RingWorld/issues/366)**,
back up the world before assembling ships. The repair prevents the observed
loss during assembly. It cannot restore blocks that have already disappeared.

### What the candidates passed

- The twelve local candidates passed 11,033 automated build tests across all three branches.
- Train collision checks passed on 26.4 Fabric, 1.21.1 NeoForge and 1.20.1 Forge.
  The two backports also reopened a saved four-car train with its identities intact.
- All 32 conflicting inventory records survived each tested save. The 26.4
  test also verified the records after a second restart.
- Both 26.4.1 dedicated servers started, saved and exited on the 26.4 candidates.
- The focused 1.21.1 Aeronautics repair passed assembly, edit, restart and
  host/guest checks with Sable 2.0.7. Repeat those checks on the final build.

### Before release

- [ ] Check the first rendered frame and frame time after a coordinate reset
  with Sodium, including a train driver and a second observer. Verify terrain,
  clouds and the 26.3 NeoForge client.
- [ ] Recheck paintings, item frames and leash knots after position and metadata
  updates. Exercise both axes of the wrapped Nether.
- [ ] Upgrade copies of 26.4 worlds on both 26.4.1 clients. Check the original
  saves, world geometry and Atlas contents.
- [ ] Follow the [release runbook](docs/RELEASE_RUNBOOK.md) on the merged
  source. Run all 14 quick targets and 140 full 26.x fixtures. Verify the
  five backport installations separately.
- [ ] Match the twelve release JARs to the tested revisions and hashes before
  approving publication.

## Priority 2 · Performance and compatibility

Development findings below apply to local builds. The published 1.6.0
files are unchanged.

1. [Atlas detail #349](https://github.com/Delaser/RingWorld/issues/349).
   **Keep Medium.** High remains available. Fixed the missing Large ring
   on High and preserved small lights when the device limits texture width.
   See the [native comparisons](docs/ATLAS_DEFAULT_349.md) and
   [memory and lighting checks](docs/ATLAS_CAPS_349.md).
2. [HexLands #350](https://github.com/Delaser/RingWorld/issues/350).
   [Optional new-world preset](examples/README.md) for circumferences
   divisible by 2,048. On seed 297 the worst step across the Small seam
   fell from 39 blocks to five. Existing worlds keep their generator.
3. [Moving structures and modpacks #98](https://github.com/Delaser/RingWorld/issues/98).
   [Remote conductor view](docs/REMOTE_CAMERA_98.md) tested with two
   players on 26.4 Fabric. The operator's rejected chunks fell from 344 to
   zero. The delayed Nether test also passed. Separate camera caches passed
   mounted round trips on 1.21.1 NeoForge and 1.20.1 Forge. Keep additional
   modpacks and acquisition of distant, untracked conductors under review.
4. [Launcher verification #179](https://github.com/Delaser/RingWorld/issues/179).
   **Skipped by owner decision.** The owner confirmed that players can find
   and install RingWorld through the Modrinth App. The public checksums for
   26.4 Fabric and NeoForge match the archived 1.6.0 files. We skipped fresh
   local installs and installed-file checks for the
   [qualification epic #168](https://github.com/Delaser/RingWorld/issues/168).

## 1.7 candidates

- Integrate the optional orbital home screen with a distributable soundtrack.
- Explore [atmospheric transitions #299](https://github.com/Delaser/RingWorld/issues/299)
  at altitude and beyond the ring walls.
- Test [terrain and biome presets #161](https://github.com/Delaser/RingWorld/issues/161)
  for seam continuity and survival progression.
- Start the [map viewer and exporter #365](https://github.com/Delaser/RingWorld/issues/365)
  with offline saves. Consider live player locations separately.
- Improve wall detailing and the way distant walls appear in the Atlas.

## Longer-term research

Evaluate [one JAR for Fabric and NeoForge #144](https://github.com/Delaser/RingWorld/issues/144)
with graphical clients and real installations. Further work on the End and
additional terrain layouts remains exploratory.

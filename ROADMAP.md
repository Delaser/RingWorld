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

1. [Atlas detail default #349](https://github.com/Delaser/RingWorld/issues/349).
   Compare High and Medium on the same worlds. Check memory use, frame times
   and first-load delay before changing the default.
2. [Hexlands #350](https://github.com/Delaser/RingWorld/issues/350).
   Reproduce the terrain discontinuity and test generation on both sides of the seam.
3. [Moving structures and modpacks #98](https://github.com/Delaser/RingWorld/issues/98).
   Test a remote conductor camera opposite the player's body. Code review
   identified a possible gap in adjacent chunks. Reproduce it in game first.
4. [Launcher verification #179](https://github.com/Delaser/RingWorld/issues/179).
   Finish the historical installation checks before closing the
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

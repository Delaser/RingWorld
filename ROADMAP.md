# RingWorld roadmap

**29 December 2026 · Published version 1.6.0 · In development 1.6.1**

The next priority is to reproduce a [report of a completely clear Nether
on 26.3 Fabric](https://github.com/Delaser/RingWorld/issues/374). The report
doesn't establish whether terrain is missing or the player can't see it.
The team is working on stability and performance. No release date is set.

## 1 · Investigate world and multiplayer problems

| Order | Work | What would settle it |
| --- | --- | --- |
| 1 | [Nether on 26.3 Fabric #374](https://github.com/Delaser/RingWorld/issues/374) | Compare published 1.6.0 with current source on a fresh world and a copied save. Check the portal destination, server blocks, saved chunks and client view at the same coordinates. Repeat after returning and reopening. Use NeoForge as a control. |
| 2 | [Aeronautics assembly #366](https://github.com/Delaser/RingWorld/issues/366) | Repeat the 1.21.1 NeoForge test on the combined build with Create 6.0.10, Aeronautics 1.3.3 and Sable 2.0.7. Both host and guest should see and edit one assembled ship across the seam. Verify its contents after restart. |
| 3 | Long journeys with Sodium and trains | Record the first rendered frame after a coordinate reset from the driver and observer views. Check terrain, clouds, vehicle alignment and frame time. Include 26.3 NeoForge. |
| 4 | Attached objects and copied worlds | Check paintings, item frames and leash knots after position and metadata changes on both Nether axes. Upgrade copies of 26.4 saves on both 26.4.1 loaders and compare geometry, inventories and Atlas contents. Keep originals untouched. |

**For players using Aeronautics on 1.6.0**, back up the world before
assembling ships. The assembly repair is in the 1.21.1 source branch.
It cannot recover blocks that have already disappeared.

## 2 · Improve smoothness and compatibility

- **Large Atlas.** Profile the six possible stalls of 38–67 ms seen during
  the combined Large High replay. Time terrain preparation, upload and
  presentation separately. Compare the same camera route, edits, lighting
  and rejoin before accepting a change. Keep Medium as the default.
- **[Conductor cameras and modpacks #98](https://github.com/Delaser/RingWorld/issues/98).**
  Try acquiring an untracked conductor from far away with and without
  RingWorld. Compare a moving train against the scripted camera jumps.
  Check the first visible frame, block edits and return to body view.
- **[HexLands #350](https://github.com/Delaser/RingWorld/issues/350).**
  Try more seeds and widths with the final cobblestone preset.
  Recheck caves, vegetation, border continuity and survival routes.
  Keep the preset optional for new worlds with circumferences divisible
  by 2,048. Existing saves retain their original generator.

## 3 · Explore for 1.7

These are candidates. Their order reflects the current development plan.

1. **Orbital home screen.** Finish the optional title screen with a
   distributable soundtrack. Check first load, frame pacing, resizing,
   remembered mute and access to the original menu.
2. **Atmosphere and walls.** Prototype [altitude and rim-view fades
   #299](https://github.com/Delaser/RingWorld/issues/299). Compare wall
   materials up close and in the distant Atlas at day and night.
3. **[Archipelago #161](https://github.com/Delaser/RingWorld/issues/161).**
   Revisit the hidden prototype's seam test and survival balance. Keep
   vanilla terrain as the default.
4. **[Ring map viewer and exporter #365](https://github.com/Delaser/RingWorld/issues/365).**
   Start with an offline save, a rotatable ring and a static export.
   Evaluate optional live player locations separately.

Longer-term research includes [one JAR for Fabric and NeoForge
#144](https://github.com/Delaser/RingWorld/issues/144) and further End layouts.

## Already merged

| Source | Earlier stability work | Latest improvements |
| --- | --- | --- |
| 26.1 through 26.4.1 | [#373](https://github.com/Delaser/RingWorld/pull/373) | [#375](https://github.com/Delaser/RingWorld/pull/375) |
| 1.21.1 | [#371](https://github.com/Delaser/RingWorld/pull/371) | [#376](https://github.com/Delaser/RingWorld/pull/376) |
| 1.20.1 | [#372](https://github.com/Delaser/RingWorld/pull/372) | [#377](https://github.com/Delaser/RingWorld/pull/377) |

- **[Atlas detail #349](https://github.com/Delaser/RingWorld/issues/349).**
  The 26.x renderer now splits large meshes into batches. The 26.4.1
  NeoForge replay displayed all 17,268,144 vertices on High and reopened
  successfully. Medium drew the distant ring sooner after terrain became
  playable in all seven paired comparisons. See the [native measurements](docs/ATLAS_DEFAULT_349.md)
  and [lighting and memory checks](docs/ATLAS_CAPS_349.md).
- **[HexLands preset](examples/README.md).** Across four 26.x Fabric
  server checks, 32,768 saved Atlas heights matched the terrain. All 48
  sampled border pairs met at Y 64. The 26.4.1 walk crossed both ways.
- **[Remote camera](docs/REMOTE_CAMERA_98.md).** The 26.4 Fabric operator
  went from 344 rejected chunks to zero. A delayed Nether test passed.
  The backports passed mounted round trips with separate camera caches.
- **[Historical launcher check #179](https://github.com/Delaser/RingWorld/issues/179).**
  The owner confirmed discovery and installation through Modrinth.
  We skipped fresh local installs for [#168](https://github.com/Delaser/RingWorld/issues/168).
  These remain historical tracking items.

## When a release is requested

The twelve development builds passed 11,123 automated tests. Release
qualification is a separate step on the chosen revisions.

- [ ] Repeat the targeted gameplay checks above on the final builds.
- [ ] Follow the [release runbook](docs/RELEASE_RUNBOOK.md) for all 14
  quick targets and 140 full 26.x fixtures. Test the same 26.4 JARs on
  26.4 and 26.4.1.
- [ ] Verify the five backport installations separately. Check Fabric and
  NeoForge on 1.21.1, then Fabric, Forge and early NeoForge on 1.20.1.
- [ ] Match all twelve release JARs to tested revisions and hashes,
  review patch notes and obtain publication approval.

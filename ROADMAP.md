# RingWorld roadmap

**30 December 2026 · Published version 1.6.0 · In development 1.6.1**

Follow the current changes on [26.x](https://github.com/Delaser/RingWorld/pull/379),
[1.21.1](https://github.com/Delaser/RingWorld/pull/380) and
[1.20.1](https://github.com/Delaser/RingWorld/pull/381).
No release date is set.

## 1 · World integrity and multiplayer

1. **[Nether visibility #374](https://github.com/Delaser/RingWorld/issues/374).**
   On Fabric 26.3 the client briefly showed fog as terrain arrived.
   Client, server and saved terrain agreed across 36,992 positions.
   We need a seed, ring dimensions, mod list, screenshot and log from
   an affected world to investigate a persistently clear Nether.
   See the [reproduction steps and controls](docs/NETHER_VISIBILITY_374.md).
2. **[Aeronautics #366](https://github.com/Delaser/RingWorld/issues/366).**
   The 1.21.1 NeoForge replay with Create 6.0.10, Aeronautics 1.3.3 and
   Sable 2.0.7 passed. The host and guest could edit one ship across the
   seam. The deck, lever and gold block survived a copied restart.
   Back up a 1.6.0 world before assembly. The repair cannot restore
   blocks already lost.
3. **Long journeys and trains.** On 26.4 Fabric with Sodium 0.9.4,
   both clients lost the first terrain frame after a coordinate reset.
   [Reusing the terrain already on the GPU](docs/COMPATIBILITY.md)
   restored all eight sampled first frames at 24 chunks. Setup still
   took 121–228 ms on the single-worker test clients. Continue to
   reduce this hitch without losing distant scenery.
4. **Attached objects and upgrades.** All 80 live attachment checks passed
   on 26.4 Fabric, including paintings, normal and glow item frames and
   leash knots on both Nether axes. Fabric and NeoForge upgrades from
   26.4 to 26.4.1 kept all four test inventories
   and all 262,144 Atlas cells per copy. The second restart changed
   zero cells.

## 2 · Performance and compatibility

5. **[Large High Atlas #349](https://github.com/Delaser/RingWorld/issues/349).**
   The [24-chunk replay](docs/ATLAS_DEFAULT_349.md) traced 54–83 ms
   pauses to CPU buffer cleanup. That work now runs on the surface
   worker. GPU cleanup stays on the render thread. Medium remains
   the default. For four edits to a complete High image, median worker
   time dropped from 2,809 to 248 ms. Keep profiling slow texture copies.
6. **[Remote cameras #98](https://github.com/Delaser/RingWorld/issues/98).**
   Send terrain near the active camera first, including across the
   coordinate seam. The [delivery tests](docs/REMOTE_CAMERA_98.md)
   cover a restricted send rate, distant camera acquisition, marker
   edits and dismount. A cold view still has to wait for terrain.
7. **[HexLands #350](https://github.com/Delaser/RingWorld/issues/350).**
   The [optional preset](examples/README.md) matched 57,344 saved
   Atlas heights and 82 border pairs across three seeds. Keep it
   opt-in for new rings with circumferences divisible by 2,048.

## Home screen and visuals

8. **[Orbital home screen](docs/ORBITAL_MENU.md).** The Large High
   preview works without loading a world. The menu retains the game
   actions, original menu and remembered music setting. The source
   build uses Minecraft's menu music unless an optional track is present.
   The 26.x visual review covered ten loader and version combinations,
   including a vanilla-menu override on 26.4.1 Fabric.
9. **[Atmosphere #299](https://github.com/Delaser/RingWorld/issues/299)
   and walls.** [Sky fading](docs/HORIZON_259.md) is off by default.
   Both 26.4.1 loaders showed the same response above both rims and
   at matching heights on ascent and descent. The day and night wall
   checks exposed [a false column under tall builds](docs/FLOATING_ATLAS_257.md).
   The shader now checks the height at each pixel. Copper weathering
   remains on hold.

## 3 · Explore for 1.7

These are candidates. Their order reflects the current development plan.

10. **[Archipelago #161](https://github.com/Delaser/RingWorld/issues/161).**
   Revisit the hidden prototype's seam test and survival balance. Keep
   vanilla terrain as the default.
11. **[Ring map viewer and exporter #365](https://github.com/Delaser/RingWorld/issues/365).**
   Start with an offline save, a rotatable ring and a static export.
   Evaluate optional live player locations separately.

Longer-term research includes [one JAR for Fabric and NeoForge
#144](https://github.com/Delaser/RingWorld/issues/144) and further End layouts.

## Earlier work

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

The development checks cover several revisions. Start release
qualification on the chosen revisions when an update is requested.

- [ ] Repeat the targeted gameplay checks above on the final builds.
- [ ] Follow the [release runbook](docs/RELEASE_RUNBOOK.md) for all 14
  quick targets and 140 full 26.x fixtures. Test the same 26.4 JARs on
  26.4 and 26.4.1.
- [ ] Verify the five backport installations separately. Check Fabric and
  NeoForge on 1.21.1, then Fabric, Forge and early NeoForge on 1.20.1.
- [ ] Match all twelve release JARs to tested revisions and hashes,
  review patch notes and obtain publication approval.

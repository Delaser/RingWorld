# Compatibility contract

RingWorld is an engine-level mod, not an ordinary content mod. Both the server
and every client need the same build. Compatibility contract version 1 applies
to Minecraft 26.1.2 and the `1.0.0+mc26.1.2` Fabric and NeoForge line.

On `port/mc-1.21.1`, the same read-only compatibility API and coordinate
semantics apply to the separate `1.0.0-beta.1+mc1.21.1` Fabric and NeoForge
Beta. That does not make the two Minecraft lines binary-compatible: clients,
servers, loaders, jars, worlds, Mixins, and shader assets must stay on their
exact line.

Minecraft 26.1 is the development compatibility floor, not yet a blanket
runtime claim. The published contract remains 26.1.2 until the exact same
loader-specific artifacts pass the 26.1, 26.1.1, and 26.1.2 qualification
matrix. Later stable versions use the same fail-closed intake described in
[`MINECRAFT_VERSION_SUPPORT_PLAN.md`](MINECRAFT_VERSION_SUPPORT_PLAN.md).

## Stable supported baseline

The release gate covers this exact foundation:

| Component | Supported contract |
| --- | --- |
| Minecraft | Java Edition 26.1.2 |
| Java | 25 or newer within Minecraft 26.1.2's supported runtime |
| Loader | Fabric Loader 0.19.3 or newer compatible 0.19.x |
| API | The Fabric API version resolved by the published RingWorld build |
| Renderer | Minecraft's vanilla terrain, entity, cloud, and shader pipeline |
| Server | Integrated and dedicated servers with RingWorld installed |
| Client | Matching RingWorld settings/atlas channel generations and format |

Content mods that only add blocks, items, recipes, sounds, mobs, or data-pack
content are the lowest-risk category, but they are not certified merely by
belonging to that category. Mods must still respect the finite Z band, the
periodic canonical X plane, and RingWorld's world-generation ownership.

Texture-only resource packs are expected to load, but the distant atlas uses
sampled map/biome colour rather than every pack's live block textures. Shader
packs are unsupported because RingWorld supplies its own terrain and cloud
shader contract.

## Minecraft 1.21.1 Beta baseline

| Component | Validated Beta contract |
| --- | --- |
| Minecraft | Java Edition 1.21.1 exactly |
| Java | 21 |
| Fabric | Loader 0.16.14 and Fabric API 0.116.15+1.21.1 |
| NeoForge | 21.1.239 |
| Renderer | Minecraft 1.21.1 vanilla terrain/entity/cloud pipeline plus RingWorld's per-render-type shader overrides |
| Server | Windows integrated and dedicated servers with the matching backport jar |
| Client | Matching format-3/mapping-4 settings and Atlas channels before initial position/chunk packets |

This Beta has extensive first-party Windows runtime evidence but no equivalent
Linux/macOS or broad modpack matrix. The unsupported renderer/worldgen/chunk/
topology families below should be treated at least as conservatively on the
backport. See the complete
[`1.21.1 limitations`](../versions/mc1.21.1/README.md#known-limitations-and-problems).

## Known unsupported combinations

These are deliberately listed as unsupported for the current dual-loader
release.
The loader probe reports a clear early log error when it finds their mod IDs;
it does not crash the game or claim that every version necessarily fails in
the same way.

| Mod / family | Mod ID | Conflict |
| --- | --- | --- |
| Sodium | `sodium` | Replaces the chunk renderer and terrain shader path |
| Iris | `iris` | Owns a shader pipeline without RingWorld's extended globals |
| VulkanMod | `vulkanmod` | Replaces the OpenGL renderer and shader contract |
| Canvas Renderer | `canvas` | Replaces Fabric's vanilla-compatible renderer path |
| Distant Horizons | `distanthorizons` | Adds an independent flat-world distant LOD |
| Bobby | `bobby` | Retains client chunks outside the transient presentation chart |
| Immersive Portals | `imm_ptl_core` | Rewrites world views and entity/chunk relationships |
| Gravity Changer | `gravity_changer` | Changes the vanilla `-Y` intrinsic gravity contract |
| C2ME | `c2me` | Rewrites chunk and world-generation internals |
| OptiFabric | `optifabric` | Replaces terrain and shader internals |
| Nvidium | `nvidium` | Replaces the already-unsupported Sodium terrain renderer |

The Java inventory is authoritative for early detection:
`RingCompatibilityContract.VERSION == 1`. Adding a new entry does not break
the API version. Changing the meaning of a published status, coordinate
domain, or method does.

## Public read-only API

`RingWorldApi.API_VERSION == 1` exposes:

```java
boolean isRingWorld(ServerLevel world)
RingWorldSettings settings(ServerLevel world)
RingGeometry geometry(ServerLevel world)
Vec3 canonicalPosition(ServerLevel world, Vec3 intrinsicPosition)
Vec3 nearestPresentationPosition(ServerLevel world, Vec3 canonicalPosition,
                                 double referencePresentationX)
Vec3 physicalPosition(ServerLevel world, Vec3 intrinsicPosition)
RingPhysicalPose physicalPose(ServerLevel world, Vec3 intrinsicPosition,
                              float yawDegrees, float pitchDegrees)
```

The API never mutates settings, world state, entities, or a client's chart.
Canonical conversion is appropriate when data enters authoritative storage.
Nearest-presentation conversion is for observer-local display only and must
never be persisted. Physical pose is a render/visualization result containing
the physical position, circumference tangent, local up, width direction, and
view direction; it is not a request to replace vanilla gravity or physics.

Third-party custom payloads remain opaque to RingWorld. A compatible mod owns
its packet conversion and must use canonical values at server ownership
boundaries and nearest images for observer relationships. The current API has
no event that grants another mod ownership of RingWorld's client chunk chart,
shader globals, saved settings, or topology folding.

## Loader boundary

The compatibility catalog, pose math, cost model, settings, and coordinate
rules are loader-neutral. Fabric and NeoForge use narrow discovery adapters
that obtain loaded mod IDs and log matching contract entries without changing
the public contract or coordinate semantics. Any later loader or Minecraft
version remains unsupported until its own runtime and multiplayer gates pass.

## Reporting an unlisted conflict

Include the RingWorld version, Minecraft version, loader and API versions,
complete mod list, relevant `latest.log` section, and whether the failure also
occurs with only RingWorld and Fabric API. An unlisted combination is
**untested**, not automatically supported.

## Validation

- 338/338 Java unit and parameterized cases pass per loader. Coverage fixes the
  compatibility/API versions, exact mod-ID matching, immutable inventory,
  cardinal physical-pose basis, measured production reference, checked
  maximum scaling, and exact atlas transport bounds.
- A real Fabric 0.19.3 client with the resolved Fabric API baseline reached the
  main menu, initialized the vanilla/Indigo renderer, and loaded all RingWorld
  resources and shaders without a false compatibility match or crash.
- Positive conflict detection is a pure deterministic test. The release gate
  does not install unsupported third-party mods merely to force their startup
  paths.

### Secondary camera chunk storage

Read the volatile storage installed on the active client chunk cache at
the time of a chart shift or a long command teleport. A second camera can
construct another storage with the same owner. The client binds a typed
getter once, without retaining any level or map. If the storage layout is
ambiguous, leave the maps untouched and log the incompatibility.

Check a stationary observer and a mounted player before and after a whole
grid shift. Confirm that the primary view centre follows the player, track
chunks remain resident on both sides, the renderer still shows the bridge
and incoming terrain is accepted. Repeat after changing view distance.

## Initial light delivery on 1.20.1

A full chunk can arrive with an earlier light snapshot when blocks are edited
on the same tick as dimension entry. The player received the resulting blocks
but never saw their individual edits. A redraw cannot recompute that light.

For a new ring or torus watch, allow pending server light updates within one
chunk of the player for 20 server ticks. The existing watch filter still limits
recipients. Moving or resizing the watch retains its original start time.
This adds no chunk loads, world scans, new packet types or periodic resends.

To verify, place a lit path across the width seam at dimension entry and
compare server light with the client on both sides of a chunk boundary.
Capture full and incremental light packets and check again after a redraw.
Repeat with placement delayed until the receiving world has settled.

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

## Projectile hits across a join

Server entity queries return each physical target once. Projectile rays compare the
target's box in the same local coordinates as the ray. The level, entity and stored
box stay unchanged. Both axes wrap in a marked toroidal Nether. The Overworld
wraps only in X. Other dimensions and client aiming use their normal logic.

Create Big Cannons uses its own narrow-phase collision loop. A NeoForge-only
optional hook passes its candidate box through the same calculation. It leaves
the projectile's sweep, armor, block impacts and damage rules to Big Cannons.
No version check or mandatory dependency is involved.

For a regression check, use a 2,048-block ring. Fire a solid shot at speed 8 in
both directions from 3.5 blocks before the join to 2.5 blocks past it. Repeat
26 blocks away and in a flat control. Check a stationary entity, a stone target
and an offset miss separately. Compare the damage count and trace locations,
including the player selection ray. Also run without the optional mod.

## Vehicles with private interpolation

Every client coordinate rebase translates live entities, packet coordinates,
and each vehicle's extra client history through ChartParticipant. Immersive
Aircraft supplies its own remote motion target and two speed samples. The
optional client hook checks the fields before applying. It preserves empty
samples, motion, steering and the number of interpolation steps.

For a two-player test, make one pilot cross the circumference in both
directions while a stationary player watches. Force a whole-grid rebase
during motion on both clients. Check the observer's vehicle position as well
as the pilot's. A pilot alone cannot detect a stale remote target.

Small Ships also sends an absolute resting position through synced entity
data. Its optional client hook resolves that point near the hull on each read
during docking. The packet, stored pose, movement codec, controls and cargo
are untouched. To verify, let an observer watch a motionless hull across the
join, then take a passenger on a full lap. Rebase while sailing and wait at
rest before dismounting. Inspect both client offsets and the saved inventory.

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

## Junctions on the periodic railway

An add-on switch can still compare raw node locations after the base track graph
has already resolved its winding. Compare each incoming and outgoing direction
using the nearest image in the node's dimension. Each pair starts afresh.
Keep the original keys, exit ordering algorithm and switch state. Check both
approaches at X=-2, 0, 2 and a matching inland junction with a reverse branch.

### Create on NeoForge maintenance releases

With Create 6.0.10 and Flywheel 1.0.6, NeoForge 21.1.268 previously skipped
the entire railway adapter. A carriage spawned at X = âˆ’16.5 in the movement
codec, then appeared at X = 2031.5 on the first client tick. The mounted
player remained in the original image. The same problem occurred with Create
alone and with Steam â€™nâ€™ Rails installed.

Use the same adapter on stable NeoForge 21.1 patches from 21.1.239 onward.
Keep Minecraft 1.21.1 and the mod interfaces above pinned. Continue checking
the class files, method descriptors and injection counts before enabling any
hooks. This policy allows a matching loader to attempt those checks. It does
not certify every later combination. Test the actual driver, a second observer,
the timetable, and X and Z joins in the Nether on each candidate.

### Entity creation and presentation coordinates

Give the original add-entity packet to the entity. Some entities use a
specialised packet to restore state such as the two corners of a glued
volume. Replacing it with a base packet can disconnect a client before the
first frame. After decoding, translate the new entity and its history once,
just before insertion into the client level. Use the nearest whole world
period on each periodic axis. A fresh spawn has no resident sections and
does not need the larger full-chart rebase interval.

Verify the dimensions of a glued volume on the opposite image, its position
after a chart rebase and the driver's view of nearby vehicles. Check both
the integrated owner and a remote observer when testing mounts.

### Saved block entity ownership

A lone legacy block entity can change its key during load only within the
chunk that owns its canonical destination on both axes. Preserve conflicting
entries and raw records held in another physical chunk. An item count in
memory alone cannot establish that the inventory survived. Check the owner
position, save, reopen, unload the moving structure and inspect the resulting
block and inventory on disk.

For an explicitly owned storage plot, also let its chunk complete the
normal post-load processor without activating legacy alias recovery.

### Stored entities and ordinary passengers

A vehicle provider may keep an attachment such as a seat inside a private
plot. Preserve that address through admission, section changes, chunk tick
and load checks, spawning, position updates and client rebases. The exemption
requires a positive ownership decision in the current level. A distant world
position alone grants no exemption. Continue projecting passengers at their
ordinary world positions. Check boarding, steering past the join, both
players' views, dismount and a complete save.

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

### Optional physics integration on both loaders

Use the same capability checks, pose projection, range calculation and
storage owner for both loaders. Only the event subscription belongs in
the platform adapter. Check the actual container and motion interfaces
without loading client classes on a dedicated server. If no provider is
present, retain vanilla chunk ownership. Test a real assembled deck with
rotation, a passenger, a loaded barrel and a restart on each loader.

For a marked Nether torus, project both X and Z relative to the reference
before transforming to a moving frame. Move the world-space centre of a
sample, leaving the storage pivot unchanged. Both dimensions can have
provider-owned plots. Their address must remain raw. Include a crossing of
both joins in one tick, a reverse crossing after restart, and a negative
control at an ordinary neighbouring coordinate.

On a dedicated server, bind optional public methods by complete signatures.
Even a name-based lookup can link unrelated client-only parameters and
return types. Keep supported covariant getters explicit. Confirm that the
server registers both storage and body motion and moves an assembled craft
through a join, since startup alone can miss a disabled motion hook.

A provider's raw chunk address is a pair. Check both components before
mapping chunk, light, biome, view-centre or unload packets. A claimed plot
must retain its original Z even in the marked Nether. Verify an ordinary
neighbouring chunk against the nearest player image in the same frame.

### Restoring multi-dimensional railway saves

Create reads the per-server railway graph while the Overworld loads, before the
Nether level attaches. During that read only, RingWorld uses the save's validated
torus marker and stored Overworld layout to interpret Nether nodes and edges.
A missing marker leaves the Nether nonperiodic even if another client previously
used a torus. Graph validation still rejects malformed markers, inconsistent
reverse edges and winding between dimensions. No block or graph migration is
required. Verify the live train and carriage IDs after restarting as well as the
stopped graph file.

### Remote vehicle cameras on NeoForge

A remote operator can see the same entity one or more laps away from its server
address. The optional rail camera bridge expresses the validated movement and both
previous positions beside the controlled entity, including Z on the marked Nether
torus. A correction updates the client position and packet codec together.
Permission, finite-value, collision and speed checks remain with the controller.
Binding requires both coordinate clamps and the matching movement history or the
client position and codec calls. Unrecognised packet layouts use their own code.
The additional camera window and its previous centre use a periodic filter so
the camera can track neighbours on either side of the join. The ordinary player
view stays separate.

### Offline Loom mapping verification on Windows

Loom 1.8.13 can regenerate its local 1.21.1 layered archive with a different
ZIP timestamp. The original pin remains valid. The additional checksum covers
only the reviewed archive of the same single mapping file. The file's SHA-256
is e2ccb07abfc7f4a045c638fa746f36be44240fcca3346974c9a0894037342fe7. The file matches
the earlier uncompressed input byte for byte. The independent namespace
comparison matched 8,254 classes, 52,445 methods and 37,679 fields. Both
Minecraft binaries and both official mapping inputs matched their inventory
pins. A different archive still requires separate review. Preserve the
reviewed project and global Loom caches when building offline.

### Player positions on moving structures

Boarding a seat can send a player position in a private storage plot. Resolve
relative X and Z against the player before asking the registered storage
provider about the pair. For a claimed position the provider must receive
the original packet and flags. Moving only one axis can make a short step
look like a collision query extending millions of blocks. The temporary
position must leave the live chunk centre and grid origin alone.

This uses the same ownership check as entity and vehicle corrections.
Ordinary commands and portals still use the nearest periodic image. This
change does not add a coordinate threshold for ownership, alter server
movement validation or change the save format.

### Independent unload warning

Small Ships 2.0.2 on NeoForge can read a detached TOML path during shutdown.
The same failure occurs without RingWorld. The shared integration leaves
third-party configuration listeners unchanged. Keep this separate from
the resting-ship position bridge, which is needed for passenger continuity.

### Fabric compilation of moving structure callbacks

The deck, passenger and reach handlers select methods that Sable contributes
at runtime. The compiler cannot resolve these selectors when it creates
the normal mapping table. Fabric compiles the three handlers separately
against the mapped main classes. The tracked entity field stays in a
mapped accessor. Both loaders check that all four callbacks are present
and still select only the expected handlers. Keep native fields and
string-based native selectors in the mapped pass.

### Shared interaction and storage rules

Block and entity reach, collision shapes, placement obstruction, projectile clipping and mounted item collection use the same local box projection. The weapon-specific attack calculation also receives a local box on games with that separate path. Minecraft still evaluates the distance, held item and permission checks. The rider's vehicle box moves into the rider's frame **before** the pickup union. Only X wraps in the Overworld. Both horizontal axes wrap in a marked Nether. Ordinary dimensions stay unchanged.

A physical chunk may normalize a block or block entity key only when the projected X and Z both address that chunk. This check also applies during registration and saves. It does not allocate new off-ring storage, grant chunk tickets, or infer ownership from a large coordinate. Pending and conflicting keys retain their original contents.

Regression probes use vanilla boats, dropped items, direct reach, projectile hits and misses, and barrels with inventory. A mod that supplies its own coordinate system must translate to world space before using these rules. Mod-specific bridges are confined to operations outside those engine paths.

### Chunk ownership and scheduling

Use the same owner decision for ticket keys, neighbouring graph entries,
region holders and generation acquisition. A tracker can recompute its
neighbours after its manager has returned. Keep the original geometry
and only a weak reference to its dimension. Check the raw address of
a loaded plot alongside the ordinary neighbour at chunk (-1, -1) on
both axes. Never create an unowned exception based on coordinate size.
The same coordinate pair must identify a watched chunk and its pending packet. Provider-owned plots keep the provider’s tracking path.

When a moving body owns interpolation samples outside vanilla entity history, a client origin shift also moves its current, previous, rendered and buffered world positions. Each mutable position moves once. Local storage addresses, rotation pivots, velocities and orientations remain unchanged. The Sable adapter resolves its public client API only when active and refreshes the bounds after the translation.

Sable performs its own pickup union. Its optional adapter hands the transformed seat box to the shared projection after conversion into world coordinates. It does not change item eligibility, player reach or the physics calculation. A two-player Deep Seas crossing on 2.0.7 exposed a 2,050-block pickup box for six ticks without this step.

If another mod replaces the placement method at the ordinary priority, the query adapter runs on that implementation. Only its entity bounds read is projected. It keeps the replacement’s extra tests, with no second implementation of placement and no version check.

The optional physics callback selector compares mapped and intermediary descriptors without loading game classes. This avoids starting a second transformation during player class loading on NeoForge.

During a presentation reset the client checks the packet delta base separately. A remote player can already be visible in ordinary terrain while its movement packets still use an owned private address. The visible history moves with the camera. The private anchor stays in its original frame.

### Sodium visibility and clouds on 1.21.1

Sodium's viewport uses the same camera-local terrain bounds as the RingWorld
renderer. Section centres arrive in world coordinates. Tree queries are
already camera-relative. The view is captured once per viewport and the
renderer retains its frustum planes, face selection and occlusion settings.
Outside a ring or marked Nether it keeps the original bounds.

The two loader manifests request the same Sodium cloud override as 1.20.1.
Sodium's replacement cancels Minecraft's cloud pass before the ring can
supply its cloud height, curvature and wall limits. The override applies at
startup, so ordinary worlds also use Minecraft's cloud renderer while both
mods are installed. No player configuration is edited.

### Offline Loom mapping verification on Windows

Loom 1.8.13 can regenerate its local 1.21.1 layered archive with a different
ZIP timestamp. The original pin remains valid. The additional checksum covers
only the reviewed archive of the same single mapping file. The file's SHA-256
is e2ccb07abfc7f4a045c638fa746f36be44240fcca3346974c9a0894037342fe7. The file matches
the earlier uncompressed input byte for byte. The independent namespace
comparison matched 8,254 classes, 52,445 methods and 37,679 fields. Both
Minecraft binaries and both official mapping inputs matched their inventory
pins. A different archive still requires separate review. Preserve the
reviewed project and global Loom caches when building offline.

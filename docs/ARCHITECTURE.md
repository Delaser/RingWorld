# Architecture

## Scope

RingWorld replaces the Overworld's horizontal topology with a finite cylinder:

- X is a periodic circumference;
- Z is a finite band width;
- Y is ordinary Minecraft height;
- real simulation uses intrinsic Minecraft coordinates;
- the client embeds those coordinates into a cylinder for display.

The mod does not put entities into literal Cartesian coordinates around a star.
That choice preserves vanilla movement and gravity while still producing a
curved visual world.

The implementation spans five coupled layers:

| Layer | Responsibility |
| --- | --- |
| Geometry/topology | Pure wrapping, shortest distances, presentation images, and cylindrical transforms |
| Worldgen/storage | Periodic noise, canonical chunks, finite width, void exterior, and rims |
| Server simulation | Canonical entity storage, tracking, queries, interaction, ticks, and movement validation |
| Network/client charts | Required settings handshake and canonical-to-nearest-image packet mapping |
| Rendering | Curved chunks/entities/clouds, fixed sky, complete-ring LOD texture, and culling |

## Loader boundary

Fabric has the validated client/runtime implementation, and NeoForge has a
dedicated-server bootstrap plus complete graphical-client parity checkpoint.
The architecture targets a
loader-neutral core with thin Fabric and NeoForge adapters. Geometry,
topology, persistent settings, atlas formats, atlas-pregeneration model and
cursor, coordinate transforms, protocol models, renderer math, mixin behavior
that is valid on both loaders, and their tests belong to shared code.

Platform-owned code is limited to:

- mod metadata and entrypoints;
- lifecycle, command, connection, tick, chunk, and render event registration;
- custom-payload registration, sending, and handler scheduling;
- game/configuration directory discovery;
- loader dependency declarations, packaging, and launch fixtures.

The active source boundary makes this enforceable: shared code lives under
`src/main/java` and `src/client/java`. `verifyLoaderBoundary` rejects either
loader API namespace in those shared trees. Fabric adapters live in
`src/platform/fabric` and
`src/platform/fabricClient`; NeoForge adapters live in `src/platform/neoforge`
and `src/platform/neoforgeClient` and are built by the `neoforge` ModDevGradle
module. NeoForge receives parallel platform trees rather than copies of shared
domain behavior.

New features should depend on small RingWorld-owned platform interfaces rather
than importing a loader API into shared domain code. Both adapters must
preserve the same saved-data and network formats. The shared client
`RingClientPayloadTransport` and `RingWorldClientSession` keep payload
sends/capability checks and teardown loader-neutral; each loader supplies its
own narrow transport and lifecycle registration. NeoForge also registers the
shared ring-surface render pipeline in its client event and packages the shared
client mixins and resources. Its 26.1.2.87 client loaded those resources,
acknowledged the historical alpha-3 format 2, and passed a complete-atlas
tangent/handoff/radial projection gate in a copied production integrated
world. Fresh release-candidate evidence must instead acknowledge format 3 and
the corrected annular terrain mapping. The seam/rim,
time/weather, lifecycle, worldgen/structure, headless-atlas, and dedicated
two-client gameplay gates also pass. Local Fabric and NeoForge package parity
is complete; distributed artifacts remain Fabric-only until final candidate
review and owner-approved NeoForge publication.

## The three coordinate domains

Most difficult bugs in this project are caused by using a valid coordinate in
the wrong domain.

### 1. Canonical intrinsic coordinates

This is the authoritative server and save space.

For circumference `C` and width `W`:

```text
0 <= X < C
minZ = -W / 2
maxZ = minZ + W - 1
```

Y is vanilla height. Blocks, canonical chunks, scheduled ticks, persistent
entities, and server watch state use this domain.

Runtime block entities share that ownership rule. A local neighbour step may
ask for X=`-1` or X=`C`, but the server `LevelChunk` converts that position to
the canonical key before block-state mutation, block-entity lookup/removal, or
serialization. This makes a double chest spanning `C-1`/`0` one ordinary
54-slot container. Client chunks are excluded because their nearby
presentation-chart keys are transient render state, not persistent ownership.
During saved-chunk post-load, a narrowly scoped RingWorld context prevents
vanilla's wrong-chunk repair from collapsing a periodic alias before ownership
can be resolved. X wraps in the Overworld and both X and Z wrap in a
marked Nether. The restored coordinates must map to the exact corrected
position within the physical owner chunk. A lone saved alias moves to its
canonical key. If both keys contain different block entities, both NBT
payloads remain addressable for explicit recovery. The mod never guesses
which inventory should win.
Direct saved entries are reconciled only after the complete post-load list is
known, and packed pending NBT reserves its canonical key before alias
promotion. Save/removal lookup preserves an exact alias whether it is already
live or still packed, so list or map iteration order cannot discard an
inventory.

`RingGeometry.wrapX`, `RingBlockCoordinates`, and
`RingChunkCoordinates.wrapChunkX` perform the conversion. Integer block
positions use `RingBlockCoordinates.canonicalBlockPos` when crossing a server
ownership boundary. Its nearest-image operation is presentation-only and must
never supply a saved position, ownership key, or canonical lookup/cache key.
`RingTopology` delegates its integer block operations to that single owner and
supplies the remaining higher-level operations.

### 2. Client presentation coordinates

The client keeps the nearest periodic image around its current view. For a
2048-block circumference, canonical X=2 might be displayed at X=2050 after a
positive seam crossing.

```text
presentationX = canonicalX + chartIndex * C
```

`RingPosition` records `(canonicalX, chartIndex)`. `ClientRingState` advances
the chart by selecting the canonical image nearest the previous presentation
position. The chart:

- keeps camera motion continuous;
- lets chunks and entities immediately beyond the seam occupy nearby values;
- is not saved;
- is not sent as chunk ownership;
- must be discarded/re-keyed after a command-scale teleport.

Code that must move toward the next +X seam uses
`RingGeometry.nextPositiveSeamX(presentationX)`. A canonical position near
`C` may be presented just below zero, so presentation code must not assume the
next local boundary is the canonical value `C`.

### 3. Physical ring/render coordinates

Rendering bends intrinsic coordinates onto a circle. With:

```text
R = C / 2π
surfaceY = 64
angle = 2π * canonicalX / C
radialDistance = R + surfaceY - Y
```

`RingGeometry.toPhysical` maps to:

```text
physicalX = Z
physicalY = radialDistance * cos(angle)
physicalZ = radialDistance * sin(angle)
```

The camera-local form used by terrain and entity rendering is:

```text
deltaAngle = 2π * shortestDelta(cameraX, vertexX) / C
vertexRadius = R + surfaceY - vertexY
cameraRadius = R + surfaceY - cameraY

localX = vertexRadius * sin(deltaAngle)
localY = cameraRadius - vertexRadius * cos(deltaAngle)
localZ = vertexZ - cameraZ
```

At the camera, intrinsic +X remains local forward/lateral movement and
intrinsic +Y remains local up. The local player therefore needs no rotating
camera or custom controls.

## End-to-end lifecycle

```mermaid
flowchart TD
    A["Loader platform initialization"] --> B["Load bootstrap ringworld.properties"]
    A --> C["Register payload codecs and server hooks"]
    D["Overworld ServerLevel load"] --> E["Load or create RingWorldSettings"]
    E --> P["Load saved structure policy"]
    E --> F["Attach geometry to the Overworld noise generator"]
    P --> Q["Attach placement policy to structure state"]
    E --> G["Load terrain atlas cache"]
    H["Player joins"] --> I["Server sends immutable geometry"]
    I --> J["Client installs RingGeometry and acknowledges"]
    J --> K["Server validates acknowledgement"]
    K --> L["Server sends atlas metadata"]
    L --> M["Client reuses matching cache or requests tiles"]
    M --> N["Complete atlas builds GPU ring surface"]
```

`RingWorldConfig` is process bootstrap state for the next new world.
`RingWorldSettings` is authoritative world persistent state. Current format 5
serializes width, circumference, seed, wall height, surface reference, terrain
mapping, immutable rim style, Atlas fidelity, terrain layout, continuous-river
choice, and structure-density choice. `ServerWorldMixin` loads or creates it before attaching geometry to the
Overworld generator, so a changed bootstrap file cannot briefly shape an
existing world. Format 1 migrates explicitly with surface reference Y=64.

The one deliberate bootstrap-time geometry use is initial spawn selection:
Minecraft asks for a new world's spawn before an Overworld has saved data.
The platform redirect supplies the already-validated new-world bootstrap
geometry to the loader-neutral `RingSpawnBounds` helper. It constrains Z away
from the two finite rims and canonicalizes every final saved spawn X after
vanilla's local safe-spawn spiral, which may cross the periodic seam. The
helper does not read configuration itself and is not a runtime policy for
saved worlds.

`RingLayoutFingerprint` covers those fields plus every rim-style and generation-policy field.
Clients independently verify it during login, and the terrain-atlas world hash
adds atlas format/sample semantics. The derivation and remaining cross-size
work are tracked in
[`DIMENSION_SCALING_PLAN.md`](DIMENSION_SCALING_PLAN.md).
The current embedded atlas scheduler and its planned reusable, resumable
service API are described in
[`ATLAS_PREGENERATION_PLAN.md`](ATLAS_PREGENERATION_PLAN.md).

`RingStructurePolicy` is separate server-only saved state. A newly created
world persists the mandatory stronghold bit and may opt into an ocean-monument
request or moderately increased built-in random-spread structure density.
Policy format 3 resolves the monument request once, before structure-start
generation, to either one canonical candidate or a typed unsatisfied result;
the terminal result is synchronously saved and never moved on reload. If an
existing RingWorld has no policy file, both guarantees remain disabled so an
upgrade cannot silently change its structure layout. Version-1 policy remains
stronghold-only. The policy is not client rendering state and is not added to
the geometry handshake.

The monument adapter binds exact built-in structure-set and structure holder
identities. It checks a bounded seed-derived candidate walk, a 64-block
seam/rim envelope, placement frequency/exclusion rules, the anchor biome, and
every vanilla 29-block surrounding-biome sample using the same periodic
climate router as generated chunks. Other scarce structures remain
unsupported until their type-specific predicates and generated graphs pass
the gate in
[`SCARCE_STRUCTURE_GUARANTEE_AUDIT.md`](SCARCE_STRUCTURE_GUARANTEE_AUDIT.md).

### Nether portal destination topology

New worlds default to the [Nether torus](NETHER_TORUS_PROTOTYPE.md).
The Overworld layout and a validated world-root `ringworld-torus-v1`
marker determine whether a server attaches two-axis periodic geometry.
The server sends the topology with the layout fingerprint. Clients keep
the Overworld Atlas inactive in both Nether modes. A marked Nether uses
the same circumference and eight times the Overworld width. Longitudinal
travel maps to Nether Z. Each dimension saves its own portal frame links.
Both the lookup and the absolute exit position use canonical coordinates.
Existing saves without the marker retain an ordinary Nether.

For an ordinary Nether, after vanilla applies its dimension
scale to a Nether-to-Overworld target, the destination Overworld
`PortalForcer` applies the finite-ring policy before either POI lookup or
portal creation:

- `X = floorMod(scaledX, circumference)`;
- Y is unchanged;
- Z is clamped to the safe creation-anchor interval. That interval excludes
  both five-block rims, three blocks for the widest frame/foundation offset,
  and vanilla's complete 16-block portal-creation sweep.

Portal POI lookup uses the canonical anchor and its `X-C`/`X+C` query images,
deduplicates candidates to canonical ownership, rejects portal blocks whose
frames could intersect a rim, and selects by periodic-X distance. This means a
portal at `C-1` can link from a target near zero without an alias portal. The
policy lives at the lookup/create ownership boundary; clamping only a final
`TeleportTransition` would be too late because vanilla may already have
loaded, searched, or created exterior Overworld state.

### Production lifecycle regression

`:runProductionLifecycleClient` is an opt-in, isolated integrated-client
regression. Before launch, its Gradle preparation task copies a named
production save from `run/saves/` into `run-production-lifecycle/saves/`; the
source save is only read. A test-only server coordinator uses Minecraft 26.1's
`TeleportTransition` path for Nether → Overworld → End → Overworld (after an
initial Overworld-to-Nether setup transition). The client opens the copy through
Minecraft's in-process world-open flow and arms that coordinator only after it
has received a complete production baseline. The client
asserts that RingWorld rendering is inactive in the non-Overworld dimensions,
then that the exact original geometry, layout fingerprint, and complete atlas
are available again after the Overworld return. It uses Minecraft's normal
integrated-server save-and-disconnect path, reopens the copied world, and
repeats the restoration assertion. This is separate from
the destructive smoke, cross-world layout-switch, and dedicated multiplayer
harnesses. Its Fabric Gradle runtime task, plus the projection and layout-switch
tasks, clears old disposable evidence before launch and retains a verifier
finalizer so a missing/failed result, missing copied save, or corrupt projection
PNG fails the invocation rather than reusing stale output.

## Long-trip client rebasing

`RingChartShift.plan` chooses an interval independently on each periodic
axis. Its unit is the least common multiple of the period and the render
grid span in blocks. Round 65,536 up to a whole unit. Once the absolute
coordinate reaches that interval, subtract whole intervals toward zero.
For example, on a 2,048 ring with a 17-section grid, 69,632.25 becomes
0.25. Stepping back to −0.25 leaves the origin alone. Only a marked Nether
torus permits a Z shift.

`ClientChartRebase` checks the local player at the start of the client tick.
It defers while the section dispatcher or asynchronous visibility update
is busy. Complete queued light work in the old chart, then translate chunk
keys, section origins, light maps, block entities and ticking indices together.
The grid alignment keeps the compiled terrain in its original slots. Snapshot
entities before changing section membership so every passenger moves once.
Translate the camera, particles, entity history, packet bases, interpolation
targets and last sent position by the same amount. This preserves relative
motion, including for a remote rider whose observer rebases on a different tick.
Paintings, item frames and leash knots also retain the block that anchors
them. Translate that block at spawn and during a rebase. Reconstructing it
from the entity centre would move an even-width painting when a later
variant update rebuilds its bounds.

This operation changes neither canonical world data nor the wire format.
Ordinary seam handling still resolves movement against the nearest image.
Renderers replacing vanilla section storage need separate verification.

## Seam movement

Natural movement deliberately avoids a teleport.

```mermaid
sequenceDiagram
    participant C as Client presentation chart
    participant N as Connection
    participant S as ServerGamePacketListenerImpl
    participant E as Canonical server entity
    C->>N: small move from C-ε to C+ε
    N->>S: continuous presentation X
    S->>S: choose image nearest current server X
    S->>E: shift source/baselines into destination chart
    S->>E: let vanilla validate a small local step
    S->>E: fold result into [0,C)
    Note over S,C: no corrective position packet
    E-->>C: later canonical packets
    C->>C: project canonical X into nearest presentation image
```

`ServerPlayNetworkHandlerMixin` moves vanilla's anti-cheat baselines with the
same chart shift. If those fields are not updated, the next normal movement
packet looks one circumference long and causes rubber-banding.

Vehicles follow the same rule. After the root vehicle folds, its passengers
are canonicalized and the player's baselines are adjusted.

Entity tracking keeps an already-established pairing for the one delivery
transition in which a folded entity's canonical destination chunk is still
pending. The entity must remain inside the player's periodic watch window;
vanilla chunk readiness still controls every initial pairing and removal after
the entity leaves that window. This prevents a stationary folded vehicle and
its passengers from disappearing without creating a second server-side image.

## Canonical chunk graph

The server must never create one chunk holder for X=-1 and another for the
equivalent last canonical chunk.

`ServerChunkManagerMixin` canonicalizes:

- chunk acquisition;
- holder lookup;
- tickets;
- forced chunks;
- chunk-loading tickets.

`ServerChunkLoadingManagerMixin` canonicalizes region acquisition and builds a
periodic `RingChunkFilter` around each player. Ticket level propagation is
joined at both X edges through `ChunkPosDistanceLevelPropagatorMixin`.

Worldgen dependencies are more subtle: vanilla builds local rectangular
regions which may refer to an alias such as chunk -1. `RingRegionContext` marks
that construction, and `BoundedRegionArrayMixin` projects equivalent X values
into the region's local bounds while the underlying holder remains canonical.

This arrangement gives one storage plane while preserving ordinary local
neighbourhoods at the seam.

## Server entities and gameplay relationships

At the end of every Overworld tick, `RingWorldServer` canonicalizes any entity
that escaped `[0,C)`. Additional mixins ensure the entity manager indexes new,
loaded, and moving entities in canonical sections.

When a seam query needs an entity section that is not yet resident,
`ServerEntityManagerMixin` canonicalizes its chunk and calls the manager's
load-queue operation directly. It must not route this through vanilla's
visibility updater: doing so can change an already-`TICKING` seam chunk to
`TRACKED`, producing an intermittent post-fold freeze even though the player
and chunk-distance graph are otherwise correct.

The vanilla entity loop normally trusts an asynchronously propagated
simulation-level graph. Its lookup is canonicalized, and
`ServerWorldMixin` supplies a nearest-periodic-player fallback when that graph
briefly retains the old side of a natural seam crossing. The fallback uses the
server's configured square simulation distance, excludes spectators, and only
affects entities already resident in the world's loaded entity list. This
prevents arrows, mobs, items, and unoccupied vehicles from freezing just after
X folds from `C` to zero without globally forcing entity ticks.

Mob navigation has one additional chart-local state boundary. At a canonical
fold, `RingWorldServer` shifts an active `PathNavigation` target and every path
node by the exact fold delta, then resets the raw-coordinate stuck and timeout
caches. The path therefore continues toward its already-selected nearest-image
target instead of retaining nodes on the departing chart.

Relationships use periodic images rather than canonical subtraction:

- high-level entity distance: `EntityDistanceMixin`;
- block/entity attack reach: `PlayerInteractionDistanceMixin`;
- entity lookup boxes: `WorldEntityLookupMixin` and
  `EntityTrackingSectionMixin`;
- entity tracking: `ServerEntityTrackerMixin`;
- projectile collision and piercing: `ProjectileUtilMixin`;
- explosion exposure and impulse: `ExplosionImplMixin`;
- AI target projection: `EntityNavigationMixin`;
- proximity effects: `ServerWorldMixin`;
- block/fluid tick keys: `WorldTickSchedulerMixin` and
  `MultiTickSchedulerMixin`.

`RingTopology.canonicalWindows` splits a query crossing the seam into canonical
storage windows and suppresses duplicate entities. A query at least one full
circumference wide scans canonical storage once.

## Client chart mapping

The server sends canonical chunk and entity coordinates. The client maps each
packet into the image nearest the local player.

Vanilla maps retain one immutable saved map centre and canonical marker
positions. A centre may be seam-equivalent to the circumference after vanilla
grid rounding; it remains a reference coordinate, not another world copy. Server
sampling projects the holder and decoration X through the image nearest that
map centre before selecting canonical chunks; player, banner, and frame marker
coordinates therefore remain local across the seam without another saved map
copy. Spawn, lodestone, and recovery compass needles use the client holder's
nearest target image. These paths are Overworld-only; the locator bar remains a
separate unsupported dynamic-pointer surface.

`ClientPlayNetworkHandlerMixin` covers:

- full chunk data, light, biome-only data, unloads, and chunk centres;
- entity spawn, sync, teleport, and vehicle correction;
- block and block-entity updates;
- chunk delta updates;
- breaking progress and block/world events;
- particles, explosions, and sounds.

Its `HEAD` packet modifiers explicitly no-op off the client thread because
they execute before vanilla queues the handler through its packet-thread
guard. The queued game-thread replay performs the actual nearest-image
mapping. Calls redirected later in the handler are already behind that guard.

For an incoming chunk centre, `RingPacketView` uses the active camera in
the current level. The rest of the inbound stream uses the installed
storage centre so adjacent chunks stay together when the camera is
opposite the body. Map blocks by their owner chunk. Player corrections
still use the body and cannot displace a remote camera's window. See the
[two-player check](REMOTE_CAMERA_98.md) for packet order and test cases.

Outbound positional block packets are converted back to canonical positions
by `ClientConnectionMixin`. This includes break/use, signs, pick-block and NBT
queries, plus command, structure, jigsaw, test-block, and test-instance editor
actions. For a block-use hit, the clicked block and hit vector
move by one identical whole-chart offset. This preserves the local clicked
face across `C-1 -> 0`; canonicalizing those values independently would turn a
valid adjacent hit into a circumference-sized server distance.

Natural small chart changes use vanilla incremental chunk updates. An explicit
large teleport may make the old and new client chunk-array windows disjoint;
the client then clears and re-keys its chunk map before accepting packets in
the new chart.

## World generation

### Periodic terrain noise

The worldgen noise domain itself is periodic, not merely repeated flat noise.
Fresh worlds use persisted mapping 4 (`ANNULAR_COMPLETE_V2`). Mapping 3
preserves the earlier complete-annular implementation and mapping 2 preserves
the first annular implementation for existing format-3 saves. All use an
orthogonal annular embedding. Mapping 4 additionally applies that embedding to
vanilla's direct `BlendedNoise` density leaf; leaving that one sampler flat was
enough to create a deterministic wall at X=16383/0 for some seeds. For source intrinsic
`(x,z)`:

```text
θ = 2π * floorMod(x,C) / C
ρ = R + z
noiseX = round(ρ * sin(θ))
noiseZ = round(ρ * cos(θ))
```

Y is unchanged.

This mapping has orthogonal circumference and width derivatives everywhere in
the admitted band. It replaces the alpha mapping, whose `noiseX` ignored Z and
whose Jacobian collapsed at quarter-ring longitudes, producing visible terrain
banding. Saved formats 1 and 2 are upgraded to format 3 with the exact legacy
mapping retained; only newly created worlds select annular terrain. Mapping
identity is persisted, handshaken, fingerprinted, and included in the atlas
world hash, so a client cannot reuse an atlas generated for the other mapping.

`RingNoiseCoordinates` precomputes sine/cosine values when `C <= 1,048,576`.
`RingNoiseRouter` applies them only to density functions tagged as actual
horizontal-coordinate consumers. Vanilla caches, interpolation wrappers,
aquifer-local coordinates, and the identity of `NoiseChunk` remain
intact. The router override is carried through `RingNoiseSamplingContext` only
for the Overworld generator. The same context wraps both real-chunk sampler
creation and `NoiseBasedChunkGenerator.iterateNoiseColumn`, the shared vanilla
base-height/base-column query path used to anchor structures before terrain
chunks exist. That private query method canonicalizes its X exactly once before
vanilla derives cell/cache/interpolation positions; Z remains unchanged. A
structure's canonical intrinsic X/Z therefore samples the same cylindrical
noise column as the eventual terrain beneath it, including when a caller asks
through an X+C presentation alias.

Mapping 3 additionally carries the same coordinates into vanilla surface
depth/secondary rules, noise-threshold rules, badlands pillars and bands,
frozen-ocean icebergs, and canonical carver seed identities. This removes the
raw `C-1 -> 0` surface discontinuity without post-generation smoothing and
keeps old mappings bit-compatible.

This makes density and surface generation meet at X=0/C while retaining vanilla terrain machinery.
It does not automatically prove every coordinate-sensitive structure
placement algorithm is periodic; structure seam coverage remains incomplete.

Vanilla also bypasses `NoiseChunk` twice during structure validation:
`OceanMonumentStructure.findGenerationPoint` and the base
`Structure.isValidBiome` path call the flat `RandomState.sampler()`. RingWorld
redirects only those validation calls when their generation context owns the
RingWorld Overworld generator. They receive a cached sampler built from the
same wrapped climate functions and spawn targets as chunk biome generation;
unmarked Nether, End, and ordinary generators retain vanilla sampling.

### Guaranteed stronghold

New RingWorlds replace vanilla's unbounded concentric stronghold positions
with exactly one deterministic seed-derived canonical start. Its Z chunk is
the centre of the finite band. Its X chunk retains eight chunks of seam
clearance, covering vanilla's 112-block piece-anchor limit without creating a
second seam image. Vanilla `StrongholdStructure` still creates every piece,
loot container, spawner, portal frame, and reference; RingWorld changes only
the placement list and, when the completed terrain-adjusted graph touches a
finite boundary, translates every piece together by the smallest required X/Z
offset. The translation is enabled only by the saved new-world policy, so a
legacy world without that policy retains its old structure layout. The policy
flag on the generator is published across worldgen worker threads.

`/locate` and Eyes of Ender receive the stronghold locator in the periodic
image nearest their origin. An Eye's transient target moves by the same exact
X delta when the entity folds back into canonical storage. Saved chunks and
structure starts remain canonical.

### Optional guaranteed ocean monument

When selected before first world load, `RingMonumentPlacement` walks at most
512 deterministic canonical chunks whose complete conservative monument
envelope stays clear of X=0/C and both finite rims. The registry adapter
persists `SATISFIED` only after the built-in placement restrictions and exact
periodic monument biome predicates pass. `StructurePlacementMixin` admits
only that saved candidate for only the bound built-in placement; vanilla may
still generate its ordinary monuments elsewhere. An exhausted or impossible
search persists a typed `UNSATISFIED` result rather than placing invalid
terrain or searching again on reload.

The forced candidate is not necessarily on vanilla's random-spread candidate
grid, so vanilla locate cannot discover it. `ChunkGeneratorLocateMixin`
mirrors vanilla's canonical `STRUCTURE_STARTS` presence/reference path for the
saved candidate, compares periodic distance against any vanilla result, and
returns the nearest presentation image. It never requests an alias chunk.

### Seam-crossing writes

`ChunkRegionMixin` canonicalizes block-entity reads, block writes, generated
entities, post-processing selection, and generation schedulers. This prevents
features written through a local seam alias from persisting non-canonical NBT
coordinates or tick keys.

### Finite width and rims

Chunks wholly outside the Z band skip noise, surface, carvers, and features.
Any feature spillover is removed during asynchronous generation. Boundary
chunks receive their saved rim style after features:

- thickness is saved per world from 1–32 blocks;
- material is deterministic and selected from one of ten palettes, including
  Nether, obsidian, and timber families;
- masonry, panels, gradient, and hybrid patterns are available for new worlds;
  retired clustered and strata IDs remain decodable for save compatibility;
- decay removes only a top-connected depth from each column, creating notches
  and a crumbling top without enclosed random holes;
- height is measured upward from world minimum Y;
- the wall is deliberately breakable;
- space outside the band is void.

Format-4 worlds save the style as part of immutable layout identity. Older
worlds migrate to the exact former five-block cobblestone/mossy appearance, so
an upgrade does not silently redecorate existing boundary chunks.

Vanilla client section meshing normally waits for all eight horizontal
neighbour chunks. A boundary section can never satisfy that rule because its
outward neighbour is intentionally absent. `ChunkBuilderBuiltChunkMixin`
treats only chunk rows beyond the finite Z range as mesh-ready placeholders;
all interior neighbours retain vanilla full-chunk and lighting requirements.

Rims are written during generation. Chunk loads preserve existing boundary blocks
and inventories, including player-placed stone bricks on top of an old rim.

## Persistence and caches

### World settings

Minecraft 26.1 namespaced saved-data identifier and dimension-owned file:

```text
ringworld:settings
<world>/dimensions/minecraft/overworld/data/ringworld/settings.dat
```

Serialized fields:

```text
width
circumference
seed
wallHeight
surfaceReferenceY
terrainNoiseMapping
wallStyle { thickness, palette, pattern, decay, format }
format
layoutFingerprint (derived, not serialized)
```

For a copied 1.21.11 RingWorld, the legacy file is:

```text
<world>/data/ringworld_settings.dat
```

When the namespaced file is absent, startup copies that legacy state
atomically into the authoritative Overworld data directory before
`SavedDataStorage` reads it. The decoded saved values continue to win over
bootstrap configuration, preserving immutable geometry. A world with
26.1 Overworld region files but no readable RingWorld settings is rejected
rather than converted in place.

New-world structure policy is stored independently at:

```text
ringworld:structure_policy
<world>/dimensions/minecraft/overworld/data/ringworld/structure_policy.dat
```

Absence means a pre-policy RingWorld and leaves its old structure placement
unchanged. This fail-closed rule is intentional existing-world compatibility,
not a missing-data migration.

### Server terrain atlas

```text
<world>/dimensions/minecraft/overworld/data/ringworld/terrain-atlas.rwat.gz
```

`RingAtlasPregenerationService` is the sole server-side Atlas writer for one
RingWorld Overworld. The upcoming-release #253 implementation adaptively targets 4 / 2 / 1
ticket-backed requests (numeric JVM overrides are fixed 1–8), with one shared
canonical cursor and independent selection/retry/lease slots. All reads and
captures remain on the server thread. Each submission checks player-queue
backpressure, and the rotating consumer explicitly captures at most one ready
chunk per tick without waiting for an earlier unfinished request. Reducing the
target drains existing requests without cancellation. Integrated owner FPS
arrives through a local server task; dedicated servers use tick pressure. The
controller backs off quickly and recovers after sustained healthy observations;
gamemaster `/ringworld chunk_gen_rate 1|2|4|8|auto` changes admission live,
retaining eight bounded slots and the original cursor/leases. A world-session
override applies to future jobs too; unload restores the JVM startup policy.
normal remote clients cannot submit FPS to influence the server. See the
adaptive thresholds and stale/paused feedback policy in the design document.

The service checkpoints every 200 ticks and reopens current format-11 storage
to verify complete coverage and matching revision before reporting completion.
An empty batch waiting on the queue is not cursor exhaustion. Pause stops new
submissions while issued work drains. Shutdown and level unload never resolve
discarded results: they freeze ordinary chunk-load captures before the stop
checkpoint/report, cancel/release every request and save only captured cells.
This prevents late save-drain callbacks from changing a reported cell count. Durable present cells drive restart, including earlier holes
beneath later completed chunks. Release failures remain reachable for retry and
block job replacement; every other lease is still attempted. A recoverable
start failure also retains its lease until cleanup succeeds. See
[policy, lifecycle and evidence](ATLAS_CONCURRENCY_253.md).

Successful server block mutations enqueue affected canonical sample cells;
the service recaptures at most 64 cells per tick and collapses extreme exact-cell
queues into Atlas tiles before they become an unbounded server-thread storm.
`RingTerrainAtlasServer` is the loader-neutral command/lifecycle/streaming coordinator:
it drains service-published dirty tiles at the existing 20-tick cadence and
streams them to persistent client subscriptions. It sends a revision commit
only after all earlier tiles have entered that player's ordered connection.
This division keeps platform registration out of the atlas lifecycle and
prevents duplicate writers.

Staged seed previews share one executor. Each world owns the interruptible
`Future` returned by `ExecutorService.submit`; unload, identity replacement,
and authoritative completion cancel that task. The sampler cooperatively checks
interruption, and server-thread publication also checks the cancelled flag and
current job identity. Do not replace this with `CompletableFuture.cancel(true)`:
it does not interrupt an already-running supplier. Do not retain and interrupt a
raw executor thread either: a late cancellation can target another world's task.
Preview cancellation never changes authoritative Atlas progress or saved terrain.

The world hash includes the complete layout fingerprint plus atlas format and
sample semantics. The atlas file has its own format version, currently 11.
The shared server column selector omits recognized detached building intervals
and keeps the underlying terrain; see [#257 sampling](FLOATING_ATLAS_257.md).
Both initial capture and live recapture store the selected block's exposed top-face height, and
records texture-luminance-corrected biome RGB for water, grass, and foliage.
Each cell also stores exposed block light from 0–15. Surface edits invalidate
the changed cell and the nearby 15-block light footprint, including across the
canonical X seam, so new or removed lamps update the distant ring without a
full regeneration. It also stores a monotonic surface revision advanced once per coalesced changed
recapture batch. Tiles do not advance a client revision independently; only
the ordered batch-commit payload does so after every changed tile.
Because a dedicated server never resource-loads Minecraft's client-owned
grass/foliage colour maps, a zero lookup falls back to the sampled block map
colour. Mycelium uses the measured vanilla top-texture colour rather than its
pink map colour. Other blocks always use map colour. Older atlas formats are ignored
and rebuilt.

The copied-1.21.11 legacy atlas remains at
`<world>/data/ringworld-terrain-atlas.rwat.gz`. It is consulted only when the
new dimension-owned file is absent, and migrates only after format, geometry,
sample layout, and world-hash validation. Once the new file exists it is
authoritative: a corrupt or mismatched new file rebuilds from canonical chunks
without falling back to possibly stale legacy data. Atomic `.tmp` replacement
makes an interrupted save recoverable on the next save or validated migration.

### Client terrain atlas

```text
<gameDir>/ringworld-cache/terrain-<worldHashHex>.rwat.gz
```

A complete matching client cache avoids retransmission on reconnect. Incoming
incomplete server tiles never erase more complete local cells. Tile application
also reports whether any present height/colour/light value actually changed. Identical
dirty-tile repeats are ignored, and only the first incomplete-to-complete
transition forces an immediate cache save and GPU surface build. Later changes
to a complete atlas publish after three quiet seconds or a ten-second maximum
delay. Texture pixels, relief, mips, and native images are prepared
asynchronously from an independent atlas snapshot; the render thread accepts
only a still-current world/revision result and owns the final GPU upload.

## Read-only compatibility API

`dev.ringworld.api.RingWorldApi` currently exposes:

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

It is server-world only, read-only, and explicitly versioned by
`RingWorldApi.API_VERSION == 1`. `settings` returns `null` outside the
Overworld; all conversion helpers require a RingWorld Overworld. Canonical
positions are suitable for server ownership, nearest-presentation positions
are transient observer-local images, and `RingPhysicalPose` provides physical
position, tangent/up/width basis, and view direction for rendering without
changing gameplay physics. It does not expose mutable client-chart ownership.

`RingCompatibilityContract.VERSION == 1` contains the loader-neutral inventory
of high-confidence unsupported mod IDs. The Fabric adapter only discovers
loaded IDs and logs matches. See [`COMPATIBILITY.md`](COMPATIBILITY.md) for the
supported baseline and integration contract.

## Gravity model

Canonical gameplay uses vanilla acceleration in intrinsic `-Y`. Rendering
turns that direction into radial outward/down at each point on the band. The
`gravityAt` method reports physical outward direction for renderers and
compatibility callers, but it is not used to replace entity physics.

This preserves vanilla assumptions in movement, fluids, fall damage, mobs,
vehicles, and projectiles.

## Failure boundaries

When diagnosing a bug, first classify it:

| Symptom | Likely domain |
| --- | --- |
| Duplicate/missing chunks or disk data | Canonical chunk graph/worldgen aliasing |
| Rubber-band at seam | Movement packet projection or anti-cheat baselines |
| Entity invisible across seam | Tracking distance or client entity projection |
| Block can be seen but not used | Outbound canonicalization or server reach |
| Camera smooth but terrain pops | Client chunk chart or curved frustum |
| Terrain bends but an entity floats | Entity tangent transform |
| Noise mismatch at seam | Density consumer tagging/router context |
| Ring backdrop follows player | Global ring mesh transform or canonical texture coordinates |
| Hard live/backdrop line | Fog, depth order, atlas alignment, or render distance |
| Unmarked Nether or End changed | Missing dimension guard |

## Per-client LOD display budget

`RingClientLodTuning` owns one session-local `RingLodQuality`. The RingWorld Map
and `/ringworld lod` select the same setting on Fabric and NeoForge. New
sessions, `/ringworld lod reset`, and disconnects all select **Medium**.

| Detail | Target sample spacing | Target mesh spacing | Texture ceiling |
|---|---:|---:|---:|
| Low | 8 blocks | 8 blocks | 4,096 × 1,024 |
| Medium | 2 blocks | 4 blocks | 16,384 × 1,024 |
| High | 1 block | 1 block | 32,768 × 2,048 |

These are targets. For example, a 512-block-wide ring has at most 128 mesh
bands across its width, even on High. The GPU's maximum texture dimension
also limits each axis. A larger texture cannot restore missing source detail.
The [native comparisons](ATLAS_DEFAULT_349.md) cover the effect on play.

The worker derives a coarser display grid from a complete Atlas. A display
sample keeps height, colour and light at its source anchor and averages water
coverage across the footprint. A device can impose a further limit on texture
size. For High, the [texture filter](ATLAS_CAPS_349.md) then uses the centre
height and combines material and light across the entire footprint. This
preserves off-centre lights. The texture and mesh share the derived snapshot.
Changing detail invalidates pending builds and local GPU resources. Generation
checks discard stale results. The saved Atlas and server settings stay intact.

## Local LOD experiments — 2026-09-06

Fabric client ticks ensure the complete LOD literal subtree exists in the connection command dispatcher used for chat validation. This works around the shared-root completion merge order; actual execution remains in Fabric’s client command dispatcher. No server command or multiplayer quality state is changed.

Client Atlas cache persistence uses RingAtlasCacheWriter: snapshots are copied on the owning client thread, then compressed and atomically written by one background worker. Pending writes coalesce per absolute path; ordered writes prevent an old session from replacing a newer queued snapshot. Ordinary revisions obey the ten-second save interval; disconnect queues the final dirty snapshot without waiting on the render thread. A JVM shutdown hook drains queued work. Save failures are logged and retried by the owning active session. Serialization buffers before GZIP as well as before disk; the file format is unchanged.

Detailed Atlas steep faces (height change at least max(3 blocks, mesh spacing)) use constant texel-centre UVs from an upper contributing sample. Gentle faces retain interpolated UVs. This prevents lower sand/water colour and coarse mip filtering from extending up steep connectors without moving physical vertices. Rim proxy bottoms extend two blocks below each local sampled finite terrain edge, rather than stopping at the reference plane.

Atlas proxy fragments write depth with the version-owned comparison direction. The proxy retains its smooth alpha fade; window-space depth interpolates from the backend far plane (1 forward, 0 reversed) to actual surface depth with opacity, so nearly invisible proxies do not punch holes in live terrain. Fully invisible fragments discard before writing depth. This allows nearer live geometry to win while preventing deeper valley faces from painting over the proxy. The existing live terrain dither is unchanged. A second proxy dither was tried and removed after owner-reported flicker. Large-ring far-plane compression remains intact.

Atlas format 9 adds a 24-bit representative side colour in a four-byte field per cell. Snapshot, tile, disk and local LOD downsampling preserve it. Metadata/tile channels are v3 and the format-derived world hash invalidates older caches for recapture. CPU/wire cell budgets grow from 8 to 12 bytes. Terrain sampling keeps foliage, logs and water coloured as before; it samples midway down locally exposed drops, averaging multiple visible directions, with a bounded eight-block subsurface fallback and no neighbour chunk loads. It is a representative material, not vertically layered cliff geometry. Distinct side colours are carried by the existing GPU vertex colour field on steep faces (U+2 marks them); top sampling and exposed light remain in the existing texture. Mesh fingerprints include distinct side colours so material edits rebuild GPU vertex data.

### Background Atlas mesh preparation (2026-09-06)

The surface builder now owns CPU geometry and native vertex packing as well as texture preparation. It uses one immutable source/display snapshot and captures wall/quality/preview inputs on the client thread. Version-owned `RingSurfaceGpu.packMesh` is CPU-only and returns explicitly owned native storage; `uploadMesh` alone accesses the GPU device. Generation invalidation and the serial worker keep obsolete results from crossing reload/session/quality boundaries. Render-thread installation still uploads complete buffers and may stall; see [the measured follow-up](ATLAS_STUTTER_2026-09-06.md).

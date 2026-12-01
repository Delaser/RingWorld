# Minecraft 1.21.1 port of the 1.5 beta feature set

## Scope and guardrails

The source is the 1.5 beta.1 mainline checkpoint `9abac63d124b1941bab1117cdc6d0030cd526b5c`; the backport branch starts from the preserved 1.21.1 release-preparation commit `31dd24d32374e16ad8e42aff5fea954e5ce9cd53`. Work is isolated in `codex/backport-1.5-beta.1-mc1.21.1`.

Port product behavior across the Fabric and NeoForge 1.21.1 adapters while preserving the Minecraft 1.21.1 / Java 21 ABI, the existing Atlas-11 data contract, and prior rain, cache ownership, streaming-floor, and save/reopen fixes. Do not copy 26.x mixins or shader bindings without matching them to 1.21.1 targets. Do not claim optional renderer compatibility until its exact runtime combination is checked. Main Build is currently using this Windows host; source work may continue in this worktree, but request its coordinator before any Gradle, native, or graphical run. No public push or upload is authorized.

## Mainline feature families to port

- Atlas service and storage: progress/accounting and seam fixes; sparse cache and populated-tile tracking; priority for live tile updates; asynchronous client cache loading/shared snapshot pages; Atlas colors, water beds, biome fidelity, and recolouring of existing worlds.
- Atlas surface rendering: two-layer Medium Atlas, shoreline/shelf detail, colour matching, cold-teleport coverage, retained rim/seam texels, incremental row uploads, and bounded GPU work.
- Renderer compatibility: deferred shader-pack Atlas rendering, ownership of shader targets and uniforms, per-sky-view draw scoping, Sodium integration fixes, and optional Distant Horizons terrain handoff with first-join notice and bounded scans.
- Gameplay and reliability: corrected dripstone collision alignment, canonical explosion sampling, interaction/portal edge cases, and the remaining cross-version fixes since the published 1.4 source.

For each family, compare the pinned 26.x implementation with the actual 1.21.1 source and loader hooks. Record behavior that cannot map cleanly to the old ABI, and prefer a narrow 1.21.1 adapter over copying newer-version internals. Keep optional mods compile-only and excluded from the runtime artifact.

## Progress

The 26.x qualification coordinator and its NeoForge worker are currently active on the same host. No Gradle builds, game runs, or GPU measurements have been started from this worktree.

First product change: Atlas mutations up to 24 blocks below the saved surface now queue a cell recapture because they can alter the sampled side-wall profile. This ports mainline `51b1dca`'s side invalidation behavior and preserves the 1.21.1 loader-neutral invalidation helper. Build and runtime verification are pending the coordinated heavy-work window.

## December 1 local source checkpoint

The portable changes are concentrated in `RingTerrainAtlas`, `RingAtlasRecaptureQueue`,
`RingSurfaceMesh`, `RingSurfaceLod`, `RingSurfaceRowUpdates`, and the server's
`ClientStream`. Atlas snapshots share copy-on-write pages. Tile and chunk coverage
follow actual sample centres, including the two partial edge chunks of an odd-width
band. Unloaded live recaptures defer until a visit or become durable missing samples
at shutdown. Populated initial tiles and live changes have separate send queues.
The upper bytes of the two RGB fields carry the optional Medium layer descriptor
inside each existing format-11 record. This backport retains its pre-beta fingerprint
algorithm, reusable workspace, explicitly owned native cache image, and strict
checkpoint fingerprint comparison. Copy these details to another version only after
checking its previous writer, reader and handshake.

The server samples water beds, saved biome colours and shallow side profiles.
`/ringworld atlas recolour` uses current-version FULL chunk sections and the saved
WORLD_SURFACE heightmap. Its 1.21.1 decoder constructs a detached ProtoChunk from
block and biome palettes. Client cache reads run on a serial worker and install
only if the originating session still owns the request. Both loaders register
the optional DH adapter. The shader understands the new Medium mesh material tags.
The existing exact chunk/section streaming proof still controls the opaque floor.

### Lightweight acceptance

A direct Java 21 `javac --release 21 -proc:none` probe compiled the changed/new
shared main, client, Fabric client and test Java files against the retained 1.21.1
mapped classes and prior release class files. A separate invocation compiled the
changed NeoForge client entrypoint against the NeoForge 21.1.239 mapped ABI and
the newly compiled shared output. Outputs went to this worktree's ignored
`.codex-tmp/abi`. These checks exclude annotation processing, resource loading,
packaging and runtime Mixin application.

JUnit Platform 1.11.4 ran 139 cases in 13 selected classes with 139 successful,
zero failed, skipped or aborted. The selection covered content identity,
workspace/cache ownership, layer encoding, sparse row selection, disk/wire
round trips, water, mesh, mipmaps, portal bounds, client tile priority, recapture
queues and the dedicated biome palette. The latest run took 11.9 seconds.
It used Java 21 with a 384 MiB heap and two available processors. No Gradle,
Minecraft or live GPU process was involved.

The non-transitive compile-only coordinate is
`maven.modrinth:distanthorizonsapi:LTP8vW3B` (API 7.2.0). Its JAR SHA-256 is
`eda4a8bec214b12a931fe82ab16478e064b4b491bf7c19ed2e4a9b1a03789d21`.
The dual-loader DH 3.3.3 runtime for 1.21.1, Modrinth version `9w34y8ai`, has
SHA-256 `864e70def5b0d54d619b940b66bb2784e91d3f3fc253064fdc1b3fc5786cbfab`.
Local bytecode inspection confirmed API major 7 and minor 2. First-join notice,
flat-render cancellation, reader restart and completion handoff await a game run.

### Remaining work

Incremental GPU transfer, optional Iris/Sodium integration, remaining gameplay
hooks and their target descriptors still require implementation or validation.
The full dual-loader build, dependency enforcement, graphical smoke and review
remain pending the coordinator's serial host slot. Existing published artifacts
and the 1.4 staging directory remain the previous release.

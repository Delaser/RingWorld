# Minecraft 1.21.1 port of the 1.5 beta feature set

## Scope and guardrails

The active 1.5.0-beta.1 source is mainline merge `815eed302feeb215adb0ea7913bd57fe6be9d3b7`. The backport branch starts from the preserved 1.21.1 release-preparation commit `31dd24d32374e16ad8e42aff5fea954e5ce9cd53`. Work is isolated in `codex/backport-1.5-beta.1-mc1.21.1`.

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

### Work remaining at the first checkpoint

Incremental GPU transfer, optional Iris/Sodium integration, remaining gameplay
hooks and their target descriptors still require implementation or validation.
The full dual-loader build, dependency enforcement, graphical smoke and review
remain pending the coordinator's serial host slot. Existing published artifacts
and the 1.4 staging directory remain the previous release.

## December 1 renderer and gameplay checkpoint

Fabric and NeoForge now target the 1.21.1 core shader ABI and the optional
Sodium 0.6.13 / Iris 1.8.8 terrain pipelines. The native water pass samples
the displayed complete Atlas, with explicit texture LOD and 3D distance for the
water-bed transition. Medium replacement faces and shoreline details share the
terrain handoff. A cold or unproven destination retains 1.21.1's opaque floor
until its existing drawable-window proof passes. Partial Atlas samples remain
visible over the neutral placeholder before a seed preview arrives.

The surface builder hashes mip rows on its worker. Each render call transfers
one mesh slice (up to 8 MiB) or up to 524,288 texture texels into a privately
owned replacement. The renderer publishes the matching texture, mesh and wall
together. Old complete surfaces can supply an exclusive spare texture after
their crossfade. A resource reload or world teardown retires pending work.
The cache writer pins copy-on-write pages during submission and materializes
their native channel buffers on its serial worker.

The Iris adapter takes a primary view's projection into the lit translucent
target and leaves pack-owned colour attachments and depth storage in place.
A separately registered centre-star program uses the vanilla position/texture
stages. The new client commands are `/ringworld shadersupport`,
`/ringworld atlascontrast` and `/ringworld lod band`. Dripstone offsets, entity
selector bounds and distance-based game events map onto the 1.21.1 methods.
DH's reader skips exterior columns of partial rim chunks.

| Optional compile-only dependency | Fabric version ID | NeoForge version ID |
| --- | --- | --- |
| Sodium 0.6.13 | `u1OEbNKx` | `Pb3OXVqC` |
| Iris 1.8.8 | `zsoi0dso` | `oXIoDcGE` |
| Distant Horizons API 7.2.0 | `LTP8vW3B` | `LTP8vW3B` |

### Source and dependency checks

Two direct Java 21 compilations covered all 76 changed or added Java files
applicable to each loader since `31dd24d`. Each compiled shared production,
client, loader entrypoint and test sources against its respective mapped
1.21.1 classes and optional JARs. Retained class outputs supplied unchanged
RingWorld classes. Annotation processing and game startup require the build
slot. The standalone JUnit run passed all 174 cases in 21 selected classes
in 12.25 seconds, with zero skipped, aborted or failed. Cache queue ordering,
active/pending native ownership, write failures, session switching, placeholder
composition, commands and shader rewrites are included.

An independent XML/JSON check counted 378 components, 770 artifacts and 770
SHA-256 pins, matched all 14 required artifacts, and rehashed the five
optional compile JARs. A Java probe applied the shipped transforms to the
vertex/fragment pair from both Sodium JARs and the terrain decoder from each
Iris JAR. All six transformed sources were idempotent. This is a source probe.
Driver shader compilation, Mixin application, framebuffer contents, camera
transitions, gameplay and DH generation still require in-game observation.

The cache-submission probe logged one 58.7 ms cold submission following the
worker change. The earlier run reported 895.6 ms. These timings came from
standalone tests on a shared host and cannot establish frame pacing.

### Coordinated runtime acceptance

1. Build both pinned Java 21 loaders with dependency verification. Check the
   packaged JARs for the shader descriptors, both Mixin lists, MPL licence,
   version and absence of bundled optional dependencies.
2. On each loader, open a disposable or copied world in a separate game root.
   Check the native Atlas, a live revision, water/shoreline, resource reload,
   crossing and reconnect. Keep 1.4 cache and production save inputs read-only.
3. For each optional stack use its own game directory and cache. Check Sodium
   curvature, active Iris pack terrain and lit ring, pack toggle, DH first-join
   notice and flat-render cancellation, sparse progress and 100% handoff.
   Report exactly which pack, loader and optional versions ran.

## December 2 Medium sampling check

Production checkpoint `5dc2ff5` matched the original `9abac63d` reference on
all 4,096 sample vectors and 32 common mesh streams. The historical 1.4
oracle produced eight failures at step 2. A single-variable control confirmed
the change in Medium sample centre introduced by mainline `725a7a0`.
The two frozen classes and the three LOD tests now pass 46/46 using the
independently generated Medium values. The previous vectors, failed output,
new reference inputs and target-specific intrinsic-coordinate contract are
documented in the [test evidence](../../src/test/fixtures/medium-reference/README.md).

## December 2 Atlas recapture and stopped-save regression

The feature reference at this checkpoint was `9abac63d`. Java checkpoint
`60b59db47f77104490b9cd1f924706c855ca3796` ports the two BitSets and five
focused tests from the [PR #329](https://github.com/Delaser/RingWorld/pull/329)
head `f41e66da7c833b45fe4686b83cc6ff24664799dd`. Each world's queue takes
its Atlas column count. Full chunk capture acknowledges each half-open sampled
row interval in both the pending and deferred sets. Selective recolour leaves
recaptures pending. Normal drains visit only pending cells and resume from
the last index, wrapping at the end. A new edit makes a parked cell runnable.
Draining it clears the old deferred bit. If still unavailable, the service
parks it again. Shutdown merges outstanding deferred work into the exact
pending set and records genuinely unavailable dirty cells as missing on disk.

| Standalone Java witness | Before, `23495c5` | After, `60b59db` |
| --- | ---: | ---: |
| 6,144 distinct edits in row 2, drained | 36,864 | 6,144 |
| Untouched cells drained / edited cells lost | 30,720 / 0 | 0 / 0 |
| Maximum batch with a budget of 64 | 64 | 64 |
| Refreshed cell (0,1) still pending after row interval [32,48) captured at 32 columns | Yes | No |
| Deferred neighbour (16,1) retained for shutdown | Yes | Yes |
| Parked cell revisited successfully after a new edit, then returned again at shutdown | Yes | No |

Both Java 21 loader ABI probes compiled the service, queue and queue tests.
The five queue tests and eight checkpoint writer tests passed (13/13),
including the one-cell fairness case with the low index immediately requeued.
The synthetic disk witness used a Java-written 2,048 by 128 Atlas with layer
`0x8422`. Java reopened all 262,144 cells. The Python verifier independently
reported the same count and unsigned content fingerprint `12306942835668107678`.
The original RGB-only validator rejected that valid file. Its format-11
reader now accounts for the two high bytes of the layer descriptor when
counting layers and retains all 32 bits of each colour word in the fingerprint.
A deliberately unavailable cell produced 262,143 present records and failed
strict completeness. Nine independent Atlas verifier tests and twelve client
diagnostic harness tests passed.

### Native save/reopen check reserved for the serial slot

Run the packaged `production-lifecycle` diagnostic on each loader with a
fresh game root and a copied complete 16,384 by 256 source. After the first
normal integrated-server disconnect, the fixture preserves `settings.dat`
and `terrain-atlas.rwat.gz` under `evidence/production-lifecycle/first-disconnect`
before reopening. After process exit, the harness preserves the second pair
under `evidence/production-lifecycle/stopped`. Both filesets must independently
decode to all 4,194,304 present records. The verifier also checks layout,
world identity and monotonic revision and reports the content fingerprint and
file hashes for each stage. Live edits may change the contents between stops.
The two reports are recorded in `terminal.json` under `lifecycleDisk`. A
failure leaves the existing disk images and copied world available for
inspection. Synthetic combinations with a partial first or final image each
failed while preserving both filesets. Both loader ABIs compiled the updated
client fixture. Native Fabric and NeoForge lifecycle results remain pending.

## December 2 merged reference and evidence reconciliation

Main Build confirmed `815eed302feeb215adb0ea7913bd57fe6be9d3b7` as the
replacement 1.5.0-beta.1 reference and reported all 11 PR checks passed.
Git identifies the original reference `9abac63d124b1941bab1117cdc6d0030cd526b5c`
as the first parent. The merge and proposed head `f41e66d` have the same
tree, `b9eee3fbeb780eabe478a5fca2918838b06092cc`.

Against the original pin, the production diff touches only
`RingAtlasRecaptureQueue` and `RingAtlasPregenerationService`. The queue and
its five tests at local checkpoint `60b59db` are byte-identical to the merge.
The service diff has the same four edits on the 1.21.1 ABI. It constructs the
queue with the world's column count and uses the updated drain and defer
signatures. No additional production edit was needed. The 13/13 focused Java
result remains attached to that checkpoint. The merge leaves the Medium
oracle, renderers, shaders and DH inputs unchanged. The earlier checks retain
their recorded source revisions and scope.

The remaining upstream changes document the queue tests and retain the
stopped save when lifecycle qualification fails, with a harness test for
retention. The 1.21.1 packaged fixture at `cb4ce85` retains the copied world
on failure and independently checks the first-disconnect and stopped images.

Main Build reported that both Minecraft 26.1.1 NeoForge trials ended with
4,194,304 cells on disk. One intermediate reopen was complete. The other
was one cell short and recovered by final shutdown. The cause was
uninstrumented. For 1.21.1, a one-cell deficit in either retained image fails
the gate even if the other image is complete. Native Fabric and NeoForge
save/reopen results await the serial host slot.

# Minecraft 1.21.1 port of the 1.5 beta feature set

## Scope and guardrails

The active 1.5.0-beta.1 source is mainline merge `815eed302feeb215adb0ea7913bd57fe6be9d3b7`. The backport branch starts from the preserved 1.21.1 release-preparation commit `31dd24d32374e16ad8e42aff5fea954e5ce9cd53`. Work is isolated in `codex/backport-1.5-beta.1-mc1.21.1`.

Port product behavior across the Fabric and NeoForge 1.21.1 adapters while preserving the Minecraft 1.21.1 / Java 21 ABI, the existing Atlas-11 data contract, and prior rain, cache ownership, streaming-floor, and save/reopen fixes. Do not copy 26.x mixins or shader bindings without matching them to 1.21.1 targets. Do not claim optional renderer compatibility until its exact runtime combination is checked. The coordinator allocates the exclusive Windows host slot for Gradle, native and graphical runs. No public push or upload is authorized.

The local packaged candidate is `c9b9367`. The two Java 21 builds passed
813 Fabric and 836 NeoForge cases. See the December 2 sections below for
the exact commits and JARs used for the stopped-disk, rendering, shaderpack
and Distant Horizons evidence.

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

## December 2 packaged qualification on Windows x64

The coordinator granted the serial host slot at `7d7526f`. Java 21.0.12.1
used an isolated Gradle home under `C:/rw-probes/b15-1211-7d7526f`. Reviewed
Loom inputs matched the dependency inventory. Both builds enforced the
Windows dependency pins offline. Runtime candidates and build logs are
retained under that probe root. Each native run uses a distinct
`dist/qualification/<run>` beneath the dedicated worktree. Its process log,
candidate inventory, disposable save and available terminal records are local.

The first diagnostic Fabric JAR had SHA-256
`c7c15b469403e67b888518aa6f7185cea36417279a374ab88e7383baa5cb7f94`.
The first full run exposed two stale shader guards and ten chunk-presence
failures. Commit `02d0b6a` corrected periodic X lookup, aligned finite-Z
sample-centre expectations, and matched the shader and refmap checks to the
packaged resources. Fabric passed 810 cases and NeoForge passed 833.
Their first complete pair had SHA-256
`90dd32e242414d1055160c249120b165b9beb4569682e3c0252a405532e20ce3` and
`67e1086ef7fad758609ffe06b507c6231e3b5a4b4b1ea7069fcc66b020611735`.

### Production save and reopen

The production source Atlas SHA-256 was
`ae281931216cadefd97700b1926343b2bd436aa522c6a3204de3f9fa72006a3c`.
Each stopped comparison below uses an independent format-11 disk count out
of 4,194,304 cells. Loaded in-game progress alone cannot establish this result.

| Commit | Loader and run | First disconnect | Final stop |
| --- | --- | ---: | ---: |
| `02d0b6a` | Fabric `b15-fab-life01` | 4,193,841 | 4,194,304 |
| `4c6c767` | NeoForge `b15-neo-life02` | 4,194,304 | 4,194,304 |
| `66bf8ca` | Fabric `b15cf01` | 4,194,304 | 4,194,304 |
| `66bf8ca` | NeoForge `b15cn01` | 4,194,304 | 4,194,304 |

NeoForge initially stopped during startup in `b15-neo-life01`. The target ABI
samples pointed-dripstone model offsets in its extended renderer overload.
The grouped redirect in `4c6c767` binds exactly one applicable call on
either baseline loader. The `66bf8ca` lifecycle pair also contains the
separate Sodium model-offset call-site fix. Its runtime SHA-256 values were
`5d0b57c8611511c2132176755e070c364c96f1e8c5922ac3208477201c1c530d` (Fabric)
and `70643d9134c1b851f871b2a1c3d6bf9dab314234515516edf427526fb6eec259` (NeoForge).
Both its Fabric images matched at revision 130, and both its NeoForge images
matched at revision 304.

### Small-world and optional-renderer failure evidence

The 2048×128 Atlas UI fixture exercises 21 captures and ordered live changes.
Fabric `b15uf01` left 132 absent cells on disk. A retained diagnostic build
(`9d8b135`, run `b15utrace1`) placed all five absent samples outside the
block-light reach of the traced birch leaf decay. With a narrower influence
calculation, `b389ce6` Fabric `b15uf02` passed at 262,144/262,144.
NeoForge `b15un02` still had 602 absent cells after the native UI checks.

Fabric `b15if02` exposed a startup conflict where Sodium replaced the
vanilla terrain layer method. At `e79a68b`, RingWorld selected Sodium's
handoff path. Fabric `b15if03` reached the shaderpack and produced all three
wall captures. Logs identified the Iris lit-terrain target. Exported Sodium
BlockRenderer bytecode calls RingWorld's dripstone offset hook. This run had
860 absent cells on disk and does not establish a passing optional stack.
There was no dedicated visual pointed-dripstone seam capture.

The light-publishing change replaces speculative neighbouring terrain
invalidations with bounded, owner-thread comparisons of published Minecraft
block-light data. Only an observed light change updates the packed light
nibble. The ordinary surface-edit queue retains its deferred-work and
durable missing-cell behavior. Packed-field and presence tests exercise the
separate light update contract. The direct shared queue remains as reconciled
against PR #329. Native evidence for this change requires its own candidates.

### Published-light candidate and direct-edit reproduction

`f9ac35d` passed 812 Fabric and 835 NeoForge cases. The frozen JAR hashes
were `195eaace8bef3f81b7834e33357365410a117de41f6c3a03abfbd46c6db8d3cb`
and `4b90282c758164aca72f0c3afe20ae1f020c526f0745f0c986ba34eecad23225`.
NeoForge `b15un04` passed all 21 UI captures and saved 262,144/262,144.
Both production lifecycle runs passed at first disconnect and final stop.
Fabric `b15cf04` saved 4,194,304 cells both times, revision 338, Atlas SHA-256
`0a06a9b60ce793a237d89facdada7b911f466a66f2b497e1cc60733f07a7317f`.
NeoForge `b15cn04` saved 4,194,304 both times at revision 142, Atlas SHA-256
`1fa1d2a46373b2012e6da739aba47c47afff95e2202310be8994c44f812eb2ce`.

Fabric Iris `b15if04` opened Complementary Reimagined r5.10, selected the
lit-terrain target, and captured all three walls. Its strict stopped-world
check failed. The complete input lost 927 cells, all in chunk column X=116.
A separate decoder compared the saved Anvil section palettes for that
column against the immutable small source. Of the 927 missing sample
columns, 909 included a real changed block state. Within them the diff
included 1,423 dark-oak, 248 oak and 40 birch leaf-property changes,
17 cave-air-to-water changes and eight removed brown mushrooms.

The 1.21.1 named Fabric bytecode calls `LevelChunk.setLoaded(false)` then
`ChunkMap.save` with the same chunk (offsets 55 and 61). NeoForge posts
`ChunkEvent.Unload` before the corresponding save at offset 81.
The new adapter observes the existing save method on both normal and unload
paths. It samples only the owning chunk's pending or deferred cells and
acknowledges each after sampling. During tick and final drains, if the FULL
ticket lookup fails, the non-loading lighting view may still hold the
completed LevelChunk or its ImposterProtoChunk wrapper. An unfinished
generation chunk cannot acknowledge an edit. A genuinely unavailable final
sample retains its durable retry marker. Material capture does not wait for
future lighting work. Later native block-light publication can update a
retained light sample independently.

### Exact-JAR qualification at `d134013`

Java 21 passed 813 Fabric and 836 NeoForge cases. The frozen runtime SHA-256
values are `c18edeef6035b33dafa1b12cfe1b78bbbb5e189011da9013e95b1e665a911731`
and `7270921715683e4a738ec9ca5d417149f5fdc3f98c461eacf280d3502316e664`.
All twelve packaged diagnostic terminal records passed their capture and
stopped disk checks. Each points to its candidate, input inventory and logs.

| Gate | Fabric run | NeoForge run | Evidence per loader |
| --- | --- | --- | --- |
| Production lifecycle | `b15cf05` | `b15cn05` | Two independently decoded 4,194,304/4,194,304 images |
| Atlas UI | `b15uf05` | `b15un05` | 21 captures, ordered live revisions, 262,144/262,144 on disk. First pause entry absent on Fabric (see December 5 correction). |
| Production noon | `b15nf05` | `b15nn05` | Tangent/handoff/radial captures, three frame traces, complete disk |
| Iris + Sodium + Complementary | `b15if05` | `b15in05` | Three wall captures, lit-terrain target, 262,144/262,144 |
| Sodium alone | `b15sf05` | `b15sn05` | Three wall captures, complete disk, near-camera defect below |
| Distant Horizons alone | `b15df05` | `b15dn05` | Three wall captures, first-join notice, complete native Atlas disk |

The unchanged production source was copied separately for each run. Fabric
first/final Atlas hashes are `6ad4a013f714bbf2ad5be7d5cef9a60f9e73eba55f2e497ed3aefb47e1f059eb`
and `c729cae45159c58923512f23d3a7eea554c62b523d4a19f7e891f72a70d4d34c`,
revisions 340/341. NeoForge hashes are `19598e4e5d0d8ccff50a33bf532cf159ebc79412186d53bf2c5fe21ec4bf6cb3`
and `f5ae8bc11a81f65d6027532189f788a00e10e868e67cc4b0c5cf9bb710c51972`,
revisions 303/304. Comparing every record found updated top/side RGB on 51
Fabric cells and 133 NeoForge cells. Presence, height, block light, water
coverage and the two layer bytes matched across each pair.

Iris 1.8.8 and Sodium 0.6.13 loaded Complementary Reimagined r5.10
(`4a61c33c87a7febe7ce898c51ca233683cd1d9854dd8fb7b0d039c88dec2fca2`).
Both Iris processes logged the lit-terrain target, and their live exported
Sodium BlockRenderer classes call the dripstone offset hook. A dedicated
pointed-dripstone seam visual and a mid-session shaderpack toggle remain
outside these results.

**Water.** Both noon captures show a narrow dark arc across the open-water
handoff. In an 800×450 box-downsample, a column scan over X=390..520 and
Y=255..290 compared the trough luma with water five pixels above and below.
The median ratio was 0.299 on both loaders, compared with 0.913 on the
archived 1.3 Fabric noon view. The resourcepack control `b15ab01` loaded
below RingWorld and reproduced 0.299. A one-entry JAR comparison changed
only `ring_surface.fsh`, ending color restoration at the legacy proxy ramp
end. Fabric `b15ab02` passed the same three projections at a ratio of 0.853.
The one-entry diagnostic JAR SHA-256 is `a6f3b32160bf8af91ec90e5a39284abcb9648738a95019b595299dd2342c7d87`.

**Sodium.** The Sodium-only captures show coarse opaque terrain close to
the camera. In `b15sd01` a diagnostic shader marked only fragments drawn
because the streaming floor increased the normal proxy alpha. The Low
triangle turned magenta. The fix supplies the active Sodium section
manager after its preparation call. It checks unbuilt visible sections
against the proxy hole, with the finite-Z and empty-section exceptions.
The surrounding LevelChunk identity, two-tick first proof, adjacent fringe
and fail-closed floor checks remain active.

**Distant Horizons.** The 3.3.3 dual-loader runtime (`9w34y8ai`, SHA-256
`864e70def5b0d54d619b940b66bb2784e91d3f3fc253064fdc1b3fc5786cbfab`)
uses its own isolated database per profile. Cold wall runs had 241/240
FullData rows across all detail levels. The Fabric DB covered only 14 of
the 64 required in-band detail-0 section coordinates. The bounded Fabric
altitude primer `b15dp01` visited four nonoverlapping 256-chunk slices of a
disposable copy and released the last forced tickets. Its resulting DB
passed SQLite integrity checking. All 64 required detail-0 keys exist;
independently decompressing their generation-step blobs yielded exactly
262,144 stage-9 columns. The DB SHA-256 was
`a3d9363fcf1b8e8dd4d945db99446064dcf83947eb1902af2895eb4ae6165c65`.
Starting the normal wall fixture from a clean small-world copy with that DB,
`b15dready1` logged 1,024/1,024 DH chunks and 262,144 DH surface samples.

### Water and DH acceptance at `df7167f`

The strict builds passed. Fabric SHA-256 was
`4fbb00819e7157f9e486ee8d1d9d18a270f50c45251609c51ef93d066d4842a4`.
NeoForge SHA-256 was
`1635c80cbf4e202f2ba25f0f9551e081684ca3572bd68c20191b8db90b602ba5`.
The two native noon projections (`b15nf06`, `b15nn06`) each produced all
three captures, all three raw frame windows and 4,194,304 saved cells.
The water-handoff luma ratio was 0.853 on each loader. The previous narrow
black arc is absent. The exact-JAR Iris runs (`b15if06`, `b15in06`) again
selected Complementary's lit-terrain target and saved 262,144/262,144 cells.

The Fabric prepared-DB run `b15df06` recorded the join notice, cancellation
of DH's flat render in the active ring, an empty placeholder, all 1,024 DH
chunks and actual render-thread selection of 262,144/262,144 DH cells.
NeoForge `b15dn06` cancelled flat rendering but changed quality every eight
seconds, interrupting each reader. NeoForge `b15ds01` held Medium through
six cloud/altitude captures, used the same immutable DB input, logged the
join notice and flat-render cancellation, then logged 1,024/1,024 DH chunks
and selection of 262,144/262,144 DH cells. The stopped native Atlas was
complete on each loader. DH-source readiness came from the separate reader
and renderer markers.

The first Sodium section-manager adapter still left the floor active on
both loaders in `b15sf06` and `b15sn06`. The diagnostic NeoForge JAR in
`b15st01` showed frame publication and delegation succeeded, while an
unbuilt nonair section blocked the section proof through Low, Medium and
High. Sodium stamps sections as they enter its search queue. Its culler
then rejects some before calling the collector's visit method. The revised
adapter records the actual visits that produced the active draw lists,
including visible sections still awaiting compilation. Resetting those
lists discards the proof. Surface sampling, server logic and storage are
unchanged in this client-only correction.

### Final packaged candidate at `c9b9367`

| Loader | Local runtime JAR SHA-256 | Unit cases | Sodium-only run | Sodium + Iris + Complementary run |
| --- | --- | ---: | --- | --- |
| Fabric | `e9d3b77b5b7b117394acf45865fc1cfea19008416dfaca2f1424868bfcfceb13` | 813 | `b15sf07` | `b15if07` |
| NeoForge | `d374db0b073d92970984fddfdf80d6ba290b17dd5cdd7b28f20e9afd2a6f59a8` | 836 | `b15sn07` | `b15in07` |

Both Windows x64 module graphs passed their strict Java 21 builds. The JAR
checks inspected version, loader, MPL declaration and licence bytes, shader
resources, Mixin configuration and absence of bundled optional mods. Of the
559 named shared contract entries, 558 were byte-identical. The remaining
byte is the external GrassColorModifier entry in the InnerClasses attribute
of RingAtlasColours: the vanilla named ABI marks that Minecraft enum abstract
and NeoForge's patched ABI omits the flag. The RingWorld method bytecode
matched. The comparison and both frozen JARs are under
`C:/rw-probes/b15-1211-7d7526f/candidate-c9b9367/`.

On both Sodium 0.6.13 ABIs, OcclusionCuller.processQueue tests visibility at
offset 20, loops on rejection at 26 and calls the one-argument visitor at
32 on acceptance. The other entry points visit the camera's root section
or apply the nearby-frustum check. Every accepted section reaches the
collector before it considers built flags. Recording that list restored
the real textured shoreline and water in the affected Low view.
All four final runs independently saved 262,144/262,144 native cells.
Every Low, Medium and High capture reported `streamingWindowComplete=true`.
Both shaderpack runs logged the Iris lit-terrain target. The in-game
controls and screenshots are retained below `dist/qualification/<run>/walls`.

The final JAR differences from `df7167f` are confined to the optional
Sodium readiness class, the new collector class and client mixin list,
plus the Fabric manifest. The water and DH results above belong to
`df7167f`. The four independently counted production lifecycle images
belong to `d134013`. Archive comparison found identical server, storage and
queue classes across these checkpoints. Rehashing the original immutable
production save after the campaign reproduced both its settings and Atlas
hashes. This bounded local campaign did not exercise a mid-session Iris
toggle or visually stage pointed dripstone at the seam in the optional
stacks. No general shaderpack or modpack compatibility claim follows.

The last native runner exited successfully. A host process scan found zero
Java/Gradle/Minecraft or campaign Python workers. The exclusive slot was
released to the coordinator. All artifacts and evidence stayed local.

### First pause menu on a cold 1.21.1 join (2026-12-05)

In the retained Fabric run `b15uf05`, the first pause screenshot has no
RingWorld Map button. The client opened the menu at rendered frame 1 before
the server processed the settings acknowledgement and sent the Atlas
identity. NeoForge run `b15un05` received metadata and installed its
0/262,144-cell Atlas before the first pause. Its screenshot shows the button.
Both runs constructed the map directly after the capture and again on reopen.
The later controls, live revisions and saved counts still have their original
evidence. The old Fabric first-visit result is a failure.

The shared menu now uses the installed Overworld geometry to offer the map
immediately. The map already shows a loading message and ticks without
pausing the server. Status requests still require a known world identity
and the negotiated channel. Both loaders resolve the client Atlas cache
relative to the game directory. After metadata, a cold cache installs the
empty server-shaped Atlas and requests tiles. The owner identified the Mac
incident as Minecraft 1.20.1. This change addresses the separate Windows
1.21.1 menu defect.

The fixture uses the same Minecraft pause action as Escape, waits for the
first captured frame to be saved, and dispatches a coordinate click through
the pause screen on first visit and reopen. Both visits require the map to
open. The packaged runner additionally checks the default-font label pixels
in the first 1920x1080, GUI-scale-4 capture against the reviewed NeoForge
frame. Replaying the archived PNGs rejected Fabric and accepted NeoForge.

Direct Java 21 compilation covered the map screen, pause mixin, client status
state and UI fixture against the named NeoForge 21.1.239 ABI. A headless
comparison supplied the same geometry and absent hash through a stand-in
for ClientRingState. The frozen c9b9367 map rejected entry and the corrected
map accepted it. Both withheld the status request, and both hid the entry
without geometry. The probe inputs are under
`C:/rw-probes/b15-1211-7d7526f/pause-entry-gywy8_go/cold-state-input/`. The two
diagnostic Python test modules passed 18 cases. The exclusive Windows
runtime slot was released to 1.20.1 before any new Gradle or game launch.
A fresh packaged first visit using real input and reviewed frames is pending
for each loader. No replacement JAR or new native result is claimed here.

The first-run movement tutorial occupies the rightmost 160x32 logical
pixels. This covered the entire original 102x20 button. Its new origin
is (6,18). At 320x240 the button ends at x=108, the toast begins at x=160,
the half-scale Atlas HUD ends at y=13.5, the button ends at y=38 and the
pause title starts at y=40. A headless replay of the actual five-row
pause grid using the respective Fabric and NeoForge 21.1.239 layout
classes put the first vanilla button at y=68 on both. It also checked
320x270, 480x270, 640x360, 960x540 and 1920x1080 logical viewports.
Inputs are in `C:/rw-probes/b15-1211-7d7526f/toast-layout-esrssukq/`.

The first-pause pixel gate now checks the new position. In an offline
control, moving the archived label to that position and covering the
full tutorial rectangle preserved the label check. Covering the label
itself failed the check. The isolated Atlas UI profiles enable the vanilla
movement tutorial. The first pause can occur before its 100-tick delay
expires. A separate ordinary first-run pause with the toast visibly on
screen remains part of the pending packaged check.

### Silent disposable client runs

For the owner’s silent-testing requirement, the three packaged launchers
set and read back `soundCategory_master:0.0` in each disposable client’s
`options.txt` immediately before starting its process. The optional-stack
wrapper uses the same packaged launch path. Both Gradle loaders call the
same helper for client launches under the isolated qualification root,
after preparation. For an ordinary-input test launched by hand, run
`python scripts/mute_backport_test_client.py <isolated-game-directory>`
after the last profile reset and before launching that directory. A failed
verification stops the launch. The setting is local to the test profile.

The helper passed on a new profile and after a simulated reset to full
volume. A failed readback prevented success. The four focused Python
modules passed 24 cases. Gradle launch-hook execution and real input/frame
checks await the Windows slot.

### Packaged first-pause verification at `85c949e` (2026-12-05)

| Loader | Frozen runtime JAR SHA-256 | Ordinary client profile | Generation shown after click |
| --- | --- | --- | --- |
| Fabric | `474833dd14d4d3bb1e55ae264b107e570771bf3dac5df997cf8195cc07910192` | `pause85-fabric` | 264/1,024 canonical chunks |
| NeoForge | `071a231f8711afb10f6030e54bcdd8c5fddce99447346870724b770b4589d728` | `pause85-neoforge` | 208/1,024 canonical chunks |

The Java 21 offline packaging tasks and Fabric refmap verifier passed on
the clean source revision. Each profile started with its frozen candidate,
an empty saves directory or no saves directory, no Atlas cache and verified
master volume 0.0. No RingWorld fixture flags were supplied. Ordinary
Singleplayer and Create New World clicks opened separate 2048x128 Survival
worlds. Both clients acknowledged format 5 and installed 0/262,144 cached
Atlas cells. The HUD appeared and advanced on both.

At 1280x960 with GUI scale 4 (320x240 logical), the first Escape exposed
the entire RingWorld Map button alongside the fully visible movement
tutorial. A Windows mouse click on its label opened the generation page.
Both first-pause F2 frames matched the reviewed 68x8 label mask exactly.
NeoForge’s additional Mods row moved Back to Game up to y=62, six pixels
higher than the five-row grid replay at this size. The map entry still
ended at y=38. On the resulting map page, the tutorial covered part of
the centered title, and Technical details overlapped the bottom of Stop
generation. Those minimum-height layout issues remain open.

The six original F2 frames are copied byte-for-byte under
`C:/rw-probes/b15-1211-7d7526f/candidate-85c949e/first-pause/`, alongside
per-loader filename and hash receipts. The frozen JARs and their hashes are
one directory above. Run logs and disposable saves are under
`dist/qualification/<profile>/`. Both clients saved all dimensions and
exited normally with master volume still 0.0. The host had zero Java
workers when the Windows slot was released. This check covered the first
ordinary visit with a visible toast. The immediate pre-metadata ordering
remains covered by the earlier isolated probe. This run used the direct
packaged launch path and did not rerun the automatic 21-frame fixture.

## 2026-12-07 Create objects and shared terrain-format object draws

Local source `0e42b8a1cb05c213aa7c90982dae806953a5b893` uses the session's active
object projection for both Flywheel embedding transforms. Create still owns its
local matrices, normals, animation, instances and render-origin lifecycle.
The shared ShaderInstance mixin now publishes an active RingWorld layout to
ChunkOffset programs only while LevelRenderer applies the actual section
shader. That scope is per shader, restores its previous value in a finally
block, and ends before NeoForge's later render-stage callbacks. A subsequent
posed object draw may reuse the same material. Ring surface and cloud programs
have no ChunkOffset. Sodium supplies its own section shader path.

The frozen December 5 NeoForge package already declared the exact Create
adapter (four common and eight client mixins), and native startup selected it
for NeoForge 21.1.239, Create 6.0.10 and Flywheel 1.0.6. The Fabric package
contains zero Create adapter classes. This work preserves that loader scope.
Java 21 offline NeoForge packaging and the six focused test classes passed
25 cases, including active and disabled correction on both sides of the seam.
Fabric remapping and compiled refmap inspection passed.

| Frozen local package | SHA-256 |
| --- | --- |
| NeoForge | `02ec4b46856228baf8459a1727f4dc86fbbc07a3518a461646521f2e837646d3` |
| Fabric | `e3708efd75b00ef260b84677fdb53f6651ac4ee9e329ec0d797d913167324f23` |

Retained packages, runner, pixel comparison script and cropped contact sheets
are under `C:/rw-probes/b15-1211-7d7526f/create-dec7/`. Each run is a
separate `dist/qualification/create-dec7-<tag>/` below this worktree, with
receipt, profile, process log, native screenshots and exit code. The pinned
Create JAR SHA-256 is `ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a`.
The native D2 fixture uses a fresh 2048x416 world, seed -2162056627494116761,
vanilla terrain, 1280x720, 70-degree FOV, an encased large cog, creative
motor and four stationary reference blocks at Y=120. Master volume was zero
in the isolated profiles. Close runs also rechecked the setting during play.

The retained packages were frozen from the source worktree before its local
source commit. No release staging was performed.

The frozen December 5 package (NeoForge SHA-256 beginning `071a231f`) passed
its original 12-capture indirect run `pre-kinetic` even though its cog
was visibly separated from its casing. In `off-kinetic` neither expected
region showed phase motion. The original near camera was about 79 blocks
from the block entity. The 1.21.1 BlockEntityRenderer default distance is
64 blocks. The close variant uses 24 blocks around X and 28.5 along Z so
both renderer paths are visible. For the positive seam, the camera is
(2044.5, 121.62, 72) and canonical target (20, 120, 100).
The ordinary camera X is 488.5 with target X 512.

For the matched close comparison, all centre frames use yaw -40.06983
and pitch 0.22372729. The pixel test spans three motor phases and counts a
pixel if any RGB channel spans more than 20 over the three PNGs. Bounds below
use inclusive native coordinates in the box (570,335) to (709,384). The
casing is centred near (640,360).

| Run tag | Renderer | Motion pixels | Motion bounds X / Y |
| --- | --- | ---: | --- |
| old-close | Indirect, original transform | 168 | 670–691 / 351–375 |
| fixed-close | Indirect, corrected transform | 120 | 633–649 / 349–371 |
| fixed-normal-close | Indirect, corrected transform, ordinary chart | 112 | 633–649 / 349–371 |
| final-normal-close | Indirect, exact candidate, ordinary chart | 110 | 633–649 / 349–371 |
| off-close | OFF, original terrain shader publication | 72 | 631–649 / 338–358 |
| final-off-close | OFF, corrected terrain shader publication | 117 | 633–649 / 349–371 |

The `old-close` diagnostic (`8dd92a6b7e5538f1eb5a60b6fe20970f9ab4e127d56a86736d92a9a1bebbbc1e`)
and `fixed-close` build (`c92a992d01d2da134027a8c2354d81972b23c8dedec02c5fa6d5c3b09d6c551a`)
differ in exactly one JAR entry, RingCreate610FlywheelTransform.class. The
raw frames show the original cog beyond the gold reference and the corrected
cog around its casing. In OFF mode the original cog turns above its casing.
The corrected OFF frames show it surrounding the casing.

A second matched diagnostic, `prior-off-close`
(`e75f72a1dfe8b1da06982b5c6bdb00979da2fa1ccc2232200e7146c2465fb9c5`),
restores only GlobalSettingsMixin.class and LegacyTerrainHandoffBlendMixin.class
from the December 5 JAR. Both profiles include a vanilla no-gravity falling
diamond block directly atop a stationary diamond block. With the old shader
publication the cog's 54 changing pixels span X631–649 / Y338–358. The cyan
blocks form separate components at X674–692 / Y322–336 and Y344–358. With
the corrected publication the cog turns on its casing and the vanilla pair
forms a connected 519-pixel region at X674–692 / Y331–358. The
`create-projection-comparison.png` sheet crops the unmodified phase-zero
PNG for each case. The three-phase PNGs and native motion logs remain in
each run directory.

In `pre-bearing` the original high-seam bearing rendered the 27-block glued
assembly, accelerated and reversed. Its first stop failed restoration. The
client requested a stop near zero degrees while the authoritative bearing
was at -58.2 degrees. The fixture now uses its existing server-angle stop
for both checks. In `final-bearing` the server requested the first stop at
-350.6 degrees and checked the exact blocks and glue. Reassembly, ordinary
save/disconnect, reopen and final disassembly passed on the candidate. The
native run captured the rotating arm, chassis, chest and shulker on the
indirect backend. This is a fixture timing correction.

On the exact Fabric candidate `fabric-objects` launched without Create,
acknowledged ring state and captured both vanilla curved-object views.
The chest and other objects remain on the curved stone platform and the
Atlas is visible behind them. Per-object GPU paths outside these fixtures,
Flywheel instancing, shaderpacks and additional Create/Flywheel versions
were outside this run. The local pixel gate `check_alignment.py` rejects
the two original close controls and accepts their corrected counterparts.

One terrain observation remains open. In `final-bearing` the rotating
structure was present, but part of the near foreground smooth-stone
platform was missing and the hand was dark. The far view drew the
platform. The old frozen `pre-bearing` and matched `prior-bearing`
shader control both drew the near platform. A fresh exact-JAR replay
`repeat-bearing` also drew it at the same camera. In the 390x105 native
foreground crop starting at (100,510), 0.77% of the first near pixels met
the platform grey threshold compared with 100% in the replay and both
controls. Both first and replay frames are in `bearing-replay.png`.
The stopped original, prior-guard and both candidate saves contain
smooth stone at (2041,118,64), (2033,118,77) and (2039,118,90) in full
chunks with the persisted light flag set. This leaves the cause of the
intermittent visual gap undetermined. Keep it separate from motor motion
and exact disassembly/restoration evidence.

The replay passed its complete 27-block bearing lifecycle and exited 0.
The local `evidence.json` binds the installed package, receipt, terminal
record, process log and all 148 native PNGs from 14 runs, including the
failed original bearing and diagnostic controls. Its SHA-256 is
`998186aa053fd7cfad9a06fa14dd336cb6c7d2ef9855978380a8c82d225b878d`.
The Windows slot was released to 1.20.1 with zero Java and campaign Python
workers. Weekly quota was 87% remaining at the final milestone check.

## 2026-12-07 bearing pitch-edge preflight

Create 6.0.10's ContraptionEntityRenderer checks for an assembled, live or
stale, render-ready entity before delegating to vanilla. Both the mapped
Fabric 1.21.1 and NeoForge 21.1.239 EntityRenderer test distance and
noCulling, inflate the intrinsic culling AABB by 0.5, replace invalid boxes
and test the primary frustum at bytecode offset 113. The separate test at 154
belongs to the leash holder. RingWorld wraps chunk collection in a curved
frustum. EntityRenderDispatcher receives the original level frustum and
applies the active curved translation and tangent rotation only at draw time.

The retained high-route far-edge image shows the arm at X338â€“456 in a 1280
pixel frame. That camera is 96 blocks away along Z and about three along X
with a 25-degree yaw offset. Its success leaves vertical pitch culling open.
The lightweight Java 21 probe under
`C:/rw-probes/b15-1211-7d7526f/create-dec7/culling/` uses the actual target
Frustum and the branch projection with default three-chunk correction. At
eye (430.5,121.62,100.5), anchor (526.5,121,100.5), yaw -90 degrees and
70-degree vertical FOV, the projected local anchor is (93.861,14.711,0).
An intentionally oversized intrinsic box covering both 13-block arms fails
at pitch -40 degrees while the rigid box and one-block root both pass.
Pitch 0 accepts all three, and -60 rejects all three. The equivalent
positive-seam crossing uses eye X=86.5, presentation anchor X=-9.5
(canonical X=2038.5), and yaw +90. This is a geometry selector.

The opt-in `ringworld.createCompatBearingFrustum` fixture records original,
forced and restored culling at fixed pitch together with a centred and fully
outside control. It logs the actual camera, inflated box, raw frustum,
distance, ready state, renderer decision, UUID and native screenshots.
A diagnostic baseline over the frozen 02ec4b46 NeoForge package changes
only the bearing fixture and its nested classes. Its SHA-256 is
`326e963fa8683a04961b8d24bb063982f60e81480695d828a0a4d7bf3bc0c102`.

The source adapter shares RingObjectTransform.rigidBounds and its independent
corner regression byte-for-byte with 1.20.1 commit 802c283. It changes only
the first isVisible invocation. A flat hit takes the vanilla path. After a
flat rejection it transforms the box in the entity's rigid frame and tests
the same frustum. The 1.21.1 LevelRenderer takes the partial tick from
DeltaTracker with the inverse of TickRateManager.isEntityFrozen(entity).
On its first frame the renderer seeds old XYZ from current XYZ after culling.
The adapter accounts for both behaviours and the renderer's model offset
without changing entity state. It preserves the separate leash-holder path.
Direct Java 21 compilation succeeded against the NeoForge ABI and all four
RingObjectTransform JUnit cases passed. These checks precede native acceptance.


## 2026-12-07 native bearing culling qualification

**Final local packages** come from `c72ac20`. Both files were frozen in
`C:/rw-probes/b15-1211-7d7526f/create-dec7/culling/candidate-c72ac20/`.
The previous 0e42b8a artifacts and controls are retained separately.

| Loader | Final package SHA-256 | Checks on that file |
| --- | --- | --- |
| NeoForge | `72f13bbfd14b7199869d68259ef22d5d72be82f9948e63c01dfdfa29c2691335` | Create 6.0.10 / Flywheel 1.0.6 OFF, ordinary and high-seam bearing |
| Fabric | `80df7d5041607a79bc985dabc4c5281c8681ca358d15df9d7a1d6e72ce3d5db0` | Mapped frustum selector, packaged startup, near/far vanilla curved objects |

The offline Java 21 build and Fabric refmap verifier passed. Fabric ran four
focused geometry tests. NeoForge ran those four and 25 Create tests. Both
exact packages contain the new common mixin and the RingWorld license. Every
native client used an isolated profile with master volume 0.0 checked before
launch and during play. The packaged Fabric views show the chest and other
objects on the curved stone platform.

The first diagnostic baseline (`frustum-baseline`) was closed normally when
its camera failed to settle. The saved player was at Y=57 with flight off.
The matched baseline and correction support the camera with one block at
Y=119 and use eye Y=121.62. The supported baseline SHA-256 is
`cc5edc4e0a35cab965b28218840f063bd26576331f301180211809ed5f1141a6`.
Seven fixture class entries differ from the previous 02ec4b46 package,
with identical production classes. All run tags below are prefixed
`dist/qualification/create-dec7-` under this worktree.

At 70-degree FOV, 1280x720, the ordinary camera was (430.5,121.62,100.5)
and the native rotating entity anchor was (526,121,100). The high-seam
camera was (2134.5,121.62,100.5) on its presentation chart, canonical
X=86.5, with anchor X=2038. Each sweep retained one UUID, and entity
distance, alive and readiness checks stayed true.

| Control | Supported baseline | Final ordinary and seam |
| --- | --- | --- |
| 0 degrees | Raw and renderer both accept | Raw and renderer both accept |
| -40 degrees | Raw and renderer both reject, arm disappears | Raw rejects, renderer accepts, arm visible |
| -40 degrees, forced visibility | Arm visible | Arm visible |
| -40 degrees, original visibility restored | Arm disappears again | Arm stays visible |
| -60 degrees | Raw and renderer both reject | Raw and renderer both reject |

The same native edge crop (X485–794, Y606–704) contains 4 magenta and 0
gold pixels on the original ordinary edge and restored frames, with only
the stationary base visible. The final ordinary edge has 26 magenta and
29 gold pixels, and its restored frame has 25 and 24. Across the seam the
counts are 25 and 29, then 26 and 32. The arm is visibly attached in each
corrected edge crop. `bearing-edge-comparison.png` under the culling
evidence directory shows the matched frames. The first 0-degree captures
in both ordinary runs show only the Atlas. The final seam centred capture
contains the bearing, with 14 magenta and 21 gold pixels in the centred
crop. Native draw decisions and visible pixels are recorded independently.

A supplemental fixture at `e774b64` repeats the 0-degree view after the
pitch sweep. Its NeoForge JAR
(`58b0ef106579a59f2a0714fecbff3774aaa84e6bb7e2930f3f5647aab73edbcb`)
differs from c72ac20 only in bearing fixture classes. In
`frustum-settled-after` the first centred crop still contained zero marker
pixels. On returning to the same camera, the rotating arm is visible with
3 magenta and 26 gold pixels, raw=true and dispatched=true. The reason for
the difference between initial and returned centred frames was not measured.
This observation supplements the c72ac20 exact-JAR results above.

The local `native-evidence.json` in the culling directory indexes six runs
and 23 native PNGs, including the empty first attempt, package hashes,
retained logs, decisions and mute checks. Its SHA-256 is
`390b4946750835abe04670be1e2fdc5abd25b2dff753bd5593eac0dc55972d1a`.
The last client saved and exited. The slot was released with zero Java and
native probe Python workers, and weekly quota was 75% remaining.

## 2026-12-08 registered Flywheel world block visuals

Local source `927177c` extends the NeoForge 21.1.239 client adapter for
Flywheel 1.0.6 on Minecraft 1.21.1. Create 6.0.10 registers
`AnalogLeverVisual` for its analog lever. Its owner extends
`SmartBlockEntity` directly and previously missed the kinetic subclass
check. The renderer now admits a registered visual in the active client
Overworld's root block-entity storage. It passes one child embedding at
the original render origin into the provider. The provider owns its local
animation and any nested embeddings. Existing embedded contexts and other
storage instances bypass admission. Create's belt, tank, gantry and
contraption hooks retain their separate Create version gate.

On a stationary camera the storage reuses its immutable entry snapshot
until ownership changes. It uploads a pose when the camera, origin,
geometry, correction setting or anchor changes, or a new visual first
renders. The per-visual finiteness checks use JOML directly. The focused
offline Java 21 NeoForge test task passed 28 cases, including exact ABI
selection, replacement during a captured traversal, stationary uploads,
anchor movement, geometry teardown and owner recreation.

The NeoForge candidate is
`C:/rw-probes/b15-1211-7d7526f/block-visual-dec8/candidate-927177c/ringworld-neoforge-1.5.0-beta.1+mc1.21.1.jar`
(SHA-256 `d742909d5b74d5a07b120a722735a2f9b7b76fbbf0571ccce715f8b8e7586540`).
The package contains the project license and MPL-2.0 metadata. The
previous c72ac20 directory retains both frozen packages. Fabric's existing
`80df7d5041607a79bc985dabc4c5281c8681ca358d15df9d7a1d6e72ce3d5db0`
file is its last qualified candidate. This change uses NeoForge's
Flywheel integration.

Each block-visual trial created a disposable 2048 x 416 Overworld with
seed `-2162056627494116761`, target (512,120,100), eye
(464.5,121.62,72.5), yaw -59.633686 degrees, pitch -2.8629453 degrees, FOV 70 and
default nearby correction. Quartz, magenta concrete and gold provide
stationary terrain references. Client options retained master volume 0.0
before launch, during play and on exit. Each trial retained four 1280 x 720
frames, the exact mod inventory, inputs and native log.

On c72ac20 the default accelerated analog lever handle floats about 35
pixels below its casing. Increasing power from 0 to 15 moves it at the
displaced position. On 927177c the default backend reports
`flywheel:indirect`; the handle moves on its casing. In the fixed image
rectangles [633,350,646,367) at the casing and [633,386,646,403) below,
the numbers of pixels changing by more than 25 in any RGB channel are
0/21 on the baseline and 11/0 on the candidate. At the stationary
camera the native owner logged one curved update across both power
states. Removal deleted its embedding, and replacing the lever created
a new visual and embedding.

The independent profile contains RingWorld, Flywheel
(`31dda15c205eb596d3b3449ef03f6af7363a6cd35b3da4bfe916b304f9e5337e`)
and a local diagnostic mod. It registers a vanilla chest provider through
Flywheel's public `SimpleBlockEntityVisualizer` builder with
`neverSkipVanillaRender()`. Its child embedding offsets a diamond cube
one block upward. The indirect frame shows the cube above the ordinary
chest beside a stationary diamond terrain block. Removing the chest
leaves the terrain block; replacing it restores the chest and cube.
Flywheel reported a finite curved parent and a fresh identity on
replacement. The mod inventory and all four frame records confirm Create was absent.

On the exact candidate the OFF lever also gives 11/0 changed pixels.
Each corresponding indirect/OFF casing crop differs by at most one RGB
level per channel over all four stages. With Flywheel OFF and Create
absent the chest and terrain reference remain visible and the added
diamond cube is absent. Replaced and removed frames agree with their
respective ownership states.

The five targeted runs are under the dedicated worktree's
`dist/qualification/block-visual-dec8-*` directories. The local
`C:/rw-probes/b15-1211-7d7526f/block-visual-dec8/` directory holds
`analog-lever.png`, `standalone-chest.png`, the diagnostic mod source
and runner and `world-block-evidence.json` with SHA-256
`58fbc4644c9bb6d32072ed7ace3f88327e004825b2b736a8f0985ba11ad7f885`.
The index binds all 20 full-size screenshots, native logs, inventories,
the two diagnostic builds and frame records. Only the diagnostic logger
changed between the baseline and corrected clients to record the selected
backend ID. Both diagnostic builds are retained outside the shipping JAR.

The existing high-seam encased-cog fixture passed all 12 captures from
the same candidate with the diagnostic provider absent. Late geometry
preserved visual and embedding identities. Origin recreation, removal
and re-add passed, and shutdown deleted all eight created embeddings
with zero failed deletes. The existing rotation check found 122 moving
pixels bounded by X633â€“649, Y349â€“371 across the stationary casing.
See `dist/qualification/create-dec7-dec8-kinetic-close/` and the local
`kinetic-regression-evidence.json` (SHA-256 `cb55b38c6eb4ab34b215ca6f4ccade11d84c50b17f087bcc846124c3e487f328`).

These runs cover the default indirect and OFF backends on Windows 11
amd64, Java 21.0.12.1 and LWJGL 3.3.3+5. The public provider and stock
lever were exercised in ordinary world storage. The existing kinetic
fixture covered the seam. Preview and offscreen storage exclusions were
checked in source; native preview, instancing-only, other mod providers,
other Flywheel versions and large-population frame timings were outside
this run. The Windows slot was released with zero Java and native-probe
Python workers. Weekly allowance was 68% remaining.

## Create factory seam checks, 13 December 2026

Windows 1.21.1 NeoForge 21.1.239 with Create 6.0.10 and Flywheel indirect.
The muted packaged run `dist/qualification/train-dec12-fac13e` used SHA-256
`223c4fa2edf651db66aa71139edeb904e00ebf289d632d71c97ac5b78ed20f71`.
Java 21 passed 41 focused NeoForge cases and 24 shared Fabric geometry cases.
Create was exercised on NeoForge only.

Two transmitters and two receivers used normal registered Redstone Link behaviours.
A flat comparison rejected the cross-seam pair before and after the network
calls. Both receivers followed 7, 12, 7, 0 as transmissions changed sides and
stopped. The test drives the transmit API directly. Creating a receiver already
in receive mode left its deferred behaviour unavailable in fac13d. The passing
fixture starts in transmit mode and switches after initialization. The range
adapter scopes geometry to the two native server comparisons and leaves the
configured radius, frequency, signal aggregation and non-ring levels alone.

Both real connector click orders, previews and client controller charts passed.
The mounted assembly and vehicle kept their identities during both crossings
and for 40 ticks afterward. A normal reopen restored the three-diamond stack at
position 3.5333314 and 3,000 of 64,000 tank units with canonical controller NBT.
All five overview frames were inspected. The diagnostic camera changes only
after the endpoint clicks. Atlas generation was active during this test.

The shared belt inventory correction flags the owning chunk on a physical seam
crossing. The 1.21.1 fixture also stops the motor and marks the controller
updated, so its successful reopen does not isolate the dirty-flag correction.
The controlled mid-transfer save belongs to the 1.20.1 lane. This pass did
not retest every contraption, rail schedules, dedicated multiplayer or add-ons.

Both backports now share the nearest-image calculation. For positive canonical
positions, nearby and one-lap lookups skip the floating-point remainder and
division. Half-lap ties, signed zero, noncanonical values and longer distances
keep the original rounding rules. Carriage distances use scalar deltas instead
of constructing a temporary shifted vector. The regression test compares
161,716 inputs with the original calculation, including half-lap neighbours.

Local synthetic timings use 15 alternating paired samples after seven warmups,
each measuring 20 passes over 65,536 seeded positions at circumference 2,048.
Median nanoseconds per pair on Java 17 were 6.79 to 1.21 nearby, 4.70 to
1.67 across the seam and 21.17 to 21.43 on scattered multi-lap inputs.
Java 21 measured 4.92 to 1.04, 3.23 to 1.56 and 12.80 to 10.27 respectively.
These measure the coordinate operation alone. They establish no frame-rate
or server tick improvement. The harness and logs are in the coordinator's
local `.codex-tmp/factory13` directory.

## 2026-12-13 | Actuator resynchronization, wide vaults and pump transfers

The same 2Ã—2Ã—2 Z-axis vault formed away from the seam but split into
separate columns at X=2047/0. With either flow direction the intended
controller owned only two blocks and the output hopper remained empty.
The corresponding offset control at X=31/32 joined eight blocks and
delivered three items. The native bounds test compares X for both Y
and Z axes. Project that comparison into the origin's nearest image,
leave the X-axis case alone, and extend the tank controller policy to
vaults. A client member at X=0 resolves its neighbour at X=-1 but
writes X=2047 to the controller tag. The stopped server stores X=2047.

A separate actuator correction handles the absolute position rebuilt
from a saved anchor when Create resets a linear actuator to its offset.
Only the result in the current client Overworld changes. No motor speed,
assembly data, controller anchor, packet protocol or saved coordinate changes.

The opt-in `ringworld.reviewWorks` client review uses an isolated
2,048-block ring. Two motors drive a piston and gantry in opposite
directions, then reverse after both cross the X=0 stripe. They carry
glued gold, red concrete, diamond and chest blocks. Create's own
`onStall()` notification requests an authoritative movement refresh
on each leg. This exercises the update path without physically jamming
the drive or setting a contraption position. Raw client coordinates and
client steps are checked before accepting the round trip. A second rig
uses paired hoppers, two vaults, mechanical pumps, fluid pipes and tanks.
A matching setup 32 blocks away provides the control.

The corrected runs used ordinary tick-driven formation and assembly.
All four vaults per run had eight members and each delivered three items.
Each single-source pump transferred the same nonzero water amount as its
local control. The stopped region files were read independently. The
nine reviewed frames per run include seven motion samples and both
logistics views. These are bounded Windows integrated checks, with no
dedicated multiplayer, add-on coverage or sustained throughput claim.

Use `-Dringworld.createCompatClient=true -Dringworld.reviewWorks=true`
in an isolated muted fixture profile. Windows NeoForge 21.1.239 with
Create 6.0.10 and Flywheel 1.0.6, Java 21. The focused Gradle results
were 18 NeoForge and one root test with no failures. The runs below are
under `dist/qualification/train-dec12-` followed by the run label.

- The earlier `lin13p` and `lin13g` exercised active saves, reopen and
  reversal. The clipped piston framing led to the dedicated side view.
  The X-axis narrow vault passed in `works01a`. The wide failure is
  `works02a`. In `works03a` server logistics passed but the new client
  assertion failed. Mixin rejected the shared remappable shadows.
  The controller field now explicitly disables remapping on both targets.
- `works04a` passed the natural crossing. Only FactoryCrossingReview.class
  changed in the follow-up which requests resynchronization.
  Exact runtime SHA-256
  `f918c8928be793bddca5a64e7b51f03182d0c4e0dc6843b1c72a0eaa77554dff`.
  Both `works05a` and `works05ha` passed. The former used a fresh world.
  The latter opened a copy of the train save with all 851,968 server
  cells, still streaming to the client during motion. Starting the player
  at 2044.5 in the save still selected the low client chart.
  Both restored 2041 to -7 and 2050.875 to 2.875. Maximum sampled X steps
  were 0.453125 and 0.265625 blocks. Each tank received 209 mB.
- In `works05ca` only the Mixin configuration changed, omitting the new
  actuator hook. The forced reset moved the client to X=2041 and the
  lower load vanished in all six subsequent frames despite successful
  server motion and logistics. This expected failure is retained.
  Diagnostic SHA-256
  `45be464ce0876e6ca5c895b0c942d6b9d9352a4b4136356889c0f7eba74d3785`.
- Supplemental `works07ha` changed only RingCreate610ClientFixture.class
  in an isolated copy. The driver positioned the observer before assembly
  and waited for the full client Atlas at player X=2047. The camera at
  X=2048 showed both loads throughout, with maximum X step 0.312 blocks
  or less. The local control resolved X=2079 and serialized X=31. The
  stationary spikes below the viaduct remain an open visual finding,
  with no causal attribution. Diagnostic SHA-256
  `4cf17a7a1d299a336fcec395aa0e8c0fdce15e7545b6932354889a8bda2a3b86`.
  The preceding 06 attempt stopped before launch on a staging path error.

## Viaduct relief and sustained transfers, 14 December 2026

Windows integrated, isolated muted clients. Focused Gradle cases passed with zero skips, Fabric 118, NeoForge 211. Source changes are shared across loaders. The renderer does not check for Create.

### Medium Atlas

The completed 2048 x 416, render distance 8, rail Z 72 world reproduced sharp triangles under the deck. The colour diagnostic identified Atlas fragments. A one-vertex test missed interpolated shoulders, and its correction faded away while the live bridge was still in view. Probe opposite banks within four lattice intervals, wrap only X, and use the higher bank. Across unequal banks require an adjoining near-level ridge and a steep descent on both sides. Retain the correction through the horizontal handoff, then restore the distant silhouette. Tall narrow natural formations can also match. Native blocks, collision, saves and wire data are unchanged.

The first pass (spike03) still stretched adjacent roofs at different heights into a green sheet. The replacement-face probe separated that case from unlayered ridges. Where a corner would join roofs separated vertically by at least 12 clear blocks, give the tile its own roof, underside and closed edges. The corresponding change in complete mesh vertices was 923,520 to 924,900. This is a geometry count, not a timing benchmark.

- Before spike02 with the camera fixture, SHA-256 a42953bdb5ffa912e8fc25cbbda5f013ec01938c8e2a0422f6129a1ab2a0df33
- After spike04, SHA-256 bfe3f9355b856a2b4221ad45a6f44a2256366b4daa542f65bbd24e0b84a3e3ef
- The final pump build differs from the after archive only in FactoryCrossingReview.class. Production classes and shaders are byte-identical.

Review works-0 through works-3 in dist/qualification/train-dec12-<run>/game/screenshots. Use -Dringworld.createCompatClient=true -Dringworld.createCompatClientMode=off -Dringworld.reviewWorks=true -Dringworld.reviewViaduct=true only in an independent copy of the test rail world. The cameras wait for complete client data. I reviewed the centre, west, east and centre return. The tall spikes are gone in these views. In the centre view [120,190) x [455,615), amber pixels (R > G + 10 and G > B + 40) fell from 3,299 to zero. These are colour counts in an affected crop. The isolated server world contains 851,968 samples. This run uses the 212,992-cell Medium display.

### Create

Use -Dringworld.createCompatClient=true -Dringworld.createCompatClientMode=off -Dringworld.reviewWorks=true -Dringworld.reviewFlow=true with the dedicated disposable factory save. A three-source water intake tests sustained pumping. The first setup leaked beside the final pipe on both the seam and control rigs. Closing just its top and bottom still allowed sideways discharge. The fixture now specifies all six face properties during direct placement and checks all four transverse neighbours. Normal gameplay pipe placement is unchanged.

At ticks 165 and 285 each pair at X 0 matched its control at X 32. The two pumps run in opposite directions. Each motion sequence also crosses X 0 and reverses with real actuator resynchronizations. The seven moving frames and both logistics frames were inspected. Stopped region files show canonical 2 x 2 x 2 vault ownership, all three gems at the correct outputs, matching water in the delivery tanks and only the twelve intake water blocks in the four inspected factory chunk sections.

- NeoForge 21.1.239 flow03, flow age=285 initial=[2448, 2448, 2448, 2448] current=[6192, 6192, 6192, 6192]. SHA-256 75ca14291c897e6fe8a4c94bf3dd37e81b7ade749bb8d6b2fd2b5d67d516951c

These runs cover the named integrated clients. Multiplayer, Mac, other view distances and wider add-on combinations remain separate.

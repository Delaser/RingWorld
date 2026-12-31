# RingWorld agent guide

This file is the first-stop operating guide for coding agents working in this
repository. Read it before changing topology, networking, world generation, or
rendering. Detailed design documents live under [`docs/`](docs/README.md).

## Mod compatibility work (13 October 2026)

The owner requires general mod compatibility without degrading the accepted
RingWorld visuals. Sodium is the first validation case, not a separate geometry
implementation. Development used `codex/mod-compatibility-core` from 1.4 source
`57efcb0`; the owner authorized integration of PRs #289/#292 on 13 October.
The completed Windows qualification and six staged JARs still belong to
`57efcb0`. Do not claim that they contain or qualify these later rendering
changes; new runtime source requires fresh candidates and qualification.
Keep renderer adapters thin and reuse the same projection, culling, material,
water, atmosphere and Atlas-handoff contract. No flat-world fallback, disabled
Atlas or weakened visual gates may be labelled compatibility. The current
private-uniform refactor preserves Minecraft's Globals ABI and publisher.
`RingFrameUniformsMixin` owns an independent 176-byte `RingWorld` block on
GameRenderer: allocate at construction, update at frame start and close at
shutdown. Reuse RingWorld-namespace projection/handoff/material GLSL and
immutable `RingRenderView` snapshots for replacement-renderer adapters. Apply equivalent behaviour across
all supported 26.x versions and both loaders. Terrain/cloud entry points are
private RingWorld resources selected by pipeline builders; do not restore stock
shader asset overrides. Optional Sodium format/binding/visibility adapters consume
this same contract. Native development validation passes all ten supported game/loader
cells, plus correction/reload, weather, objects and two-client visibility checks;
see `docs/SODIUM_COMPATIBILITY_2026_10_13.md` for exact builds and limits.
Do not infer Iris, Nvidium, shader-pack or Vulkan support from Sodium results.
The exterior-neighbour prototype was not needed and remains unintegrated.
Distant Horizons is an optional client-side source for the curved Atlas. Keep the
placeholder, completeness check and first-join notice shared across both loaders.
For the runtime probe and supported versions see [DH verification](experiments/dh-atlas-api/README.md).
Use clean natural-world copies and no-mod controls: the old floating-build save
also has gaps without Sodium. Preserve failed evidence and distinguish a harness
completion marker from visual acceptance. See `docs/COMPATIBILITY.md`.
Atlas visibility uses the actual render camera: skip the distant Atlas while
`getFluidInCamera()` is WATER, retaining GPU resources for resurfacing. Real
chunks keep vanilla environmental fog. This is a shared immersion policy, not
a renderer-mod workaround. Clear-air geometry, haze, proxy coverage/depth and
uniform layouts stay unchanged. The opt-in `ringworld.captureUnderwater`
fixture uses a disposable world and asserts camera fluid, resurfacing and
post-reload resurfacing; absent underwater Atlas buffers are intentional.
Use targeted replacement-renderer checks rather than repeating every feature
fixture against Sodium. General compatibility remains the design goal.
Comparison captures must wait for a coherent complete detailed GPU Atlas and
retirement/completion of its preceding texture crossfade. Do not require the
newest network revision or an empty worker queue. After setup teleports, wait
for the camera/rim chunks and consecutive settled ticks: an idle mesher can also
mean that chunks have not arrived. These are opt-in capture gates, not changes
to ordinary rendering or the active frozen release qualification.


## Atlas pregeneration concurrency (#253)

The owner approved integration through PR #273 on 9 October 2026. Shared
bounded ticket-backed requests use a canonical cursor and independent
retry/lease slots. The upcoming-release implementation defaults to auto, starting at four and reducing to two/one under sustained
FPS/tick pressure, with slow recovery. Absent/`auto` JVM policy selects adaptive;
explicit numeric 1–8 remains fixed (1 preserves the benchmark baseline).
`/ringworld chunk_gen_rate 1|2|4|8|auto` provides a gamemaster-only live override;
the bare command reports the target. Keep overrides world-session-local and
apply them to replacement jobs, without resuming or starting a job implicitly.
Reserve eight bounded lease slots so increases preserve the existing cursor.
Integrated owner FPS is reported through the server task queue; dedicated
servers use tick time and accept no remote FPS packets. Never cancel requests
solely to lower the admission target, or let retained retries starve. Preserve the
64-task player backpressure gate before every submission, fair out-of-order
consumption. Ready capture now follows the same 4/2/1 adaptive target, capped at
four chunks and a soft 2 ms per-tick budget (one indivisible chunk can exceed it).
Numeric request limits also bound capture, with eight requests still capped at
four captures. Preserve pause drainage and per-slot retry/release semantics. All world/Atlas
access remains on the server thread; use vanilla's asynchronous pipeline.
Cancel/failure/unload must attempt every lease, retain failed releases and block
replacement until cleanup succeeds. Freeze chunk-load captures before server
stop/world-unload checkpointing so late save-drain callbacks cannot change a
reported interruption count; ordinary user pause/cancel must not freeze them.
Durable cells are the resume journal;
never infer completion from cursor exhaustion alone. An empty request batch
waiting on queue backpressure still has work until its shared cursor is consumed.
Tests/probes are opt-in
and source-development evidence. Apply equivalent behaviour on all supported
26.x lines and both loaders. See [design/evidence](docs/ATLAS_CONCURRENCY_253.md).

## Ultra detail staging

Keep at most two groups of four CPU strips outstanding on the serial surface
worker. Queue release before replacement. The render owner must finish the
whole window before moving any live GPU pages. See [Ultra](docs/ULTRA_ATLAS.md).

## Initial Atlas transfer

Preserve ordered application, bounded in-flight work, copy-on-write page
ownership and the ordinary-tile fallback for older peers. Never hand a live
Atlas to a compressor. Test acknowledgements during edits and slow joins,
including a stalled peer beside a healthy peer. See [transfer details](docs/ULTRA_ATLAS.md#loading-and-updates).

## Server Atlas checkpoint persistence

Precise Large-server traces identify vanilla's five-minute non-flushing autosave
as an unbounded server-thread snapshot pass, plus synchronous structure-query
ticket updates and mandatory unload-queue drainage above 2,000 callbacks.
Atlas budgets do not bound those paths. Use precise operation/tick boundaries;
delayed slow-tick log timestamps and P99 windows cannot establish attribution.
Keep GC overlap separate from active work and never count unload callbacks as
unique chunks. Scheduled Overworld autosaves now queue a coordinate-only sweep:
at most 128 coordinates/four save attempts per tick, sharing its time allowance
with unload/eager work. Ordinary cleanup uses 2 ms / 256 scans or callbacks /
16 save attempts. Backlog above 2,000 or used/max heap at 80% raises that to
8 ms / 4,096 / 64; backlog at least 8,192 or heap at 90% selects
20 ms / 16,384 / 128. These are soft time limits, with vanilla's 128-active-write
backpressure retained. A fixed tiny cleanup allowance reproduced full-GC stalls;
never allow a backlog to grow indefinitely merely to honour a short deadline.
Explicit commands, flush and stop remain complete vanilla saves;
reset the ordinary-tick flag before shutdown, including after a failed tick.
One snapshot, GC or preemption can exceed the soft allowance. Optional location
checks defer once after observed chunk movement, with a maximum extra vanilla
20-tick interval; continuous movement must not starve them. Keep the three API
adapters equivalent. **Do not split the live loading-ticket graph across ticks**
without staging holder state and validating retention: the rejected trial
exposed an unloaded-future crash and new full-GC stalls. Ticket operations remain
vanilla and can still exceed a tick's allowance. The matched `cf3c5b6` run lowers
targeted bursts but has one new 682 ms full G1 compaction; that historical GC
gate is superseded by the partitioned-lighting follow-up
with zero full GCs in two repeats. Replacement release qualification stays held.
Completed-cache reopen must match the immediately preceding
resumed save, not an earlier fresh rebuild of a world that continues ticking.
See the causes and validation in
`docs/SERVER_STALL_INVESTIGATION_2026_10_10.md`.

Server Overworld lighting lookup snapshots use `RingLightSectionTable`: 256
copy-on-write partitions grouped by section column. Preserve the single lighting
writer, independent copied directories, vanilla `DataLayer` value copies,
read-cache invalidation and volatile publication timing. Never mutate a published
lookup or share mutable section values across snapshots. Client/Nether/End retain
vanilla maps. The original wrapper map remains empty after opt-in; concrete copy
methods must propagate the partitioned table, including their covariant bridge.
Whole-map cloning was the dominant avoidable allocation in the full-GC follow-up.
All six source/loader groups pass fresh generation and byte-identical reopen
checks. See `docs/SERVER_LIGHTING_SNAPSHOTS_2026_10_11.md` for measurements and
validation; full replacement-JAR qualification remains separate.

For stall profiling, disable JFR heap-statistics/ObjectCount collection: the
initial multiplayer profiler forced 0.6–0.7 second full GCs. Use GC pause events,
not summed concurrent GC duration, and retain timestamped workload windows.
Player-load callbacks only enqueue coalesced canonical coordinates. Drain them
on the owner thread with `getChunkNow`, sharing the ready-capture 4/2/1 limit
and soft 2 ms budget. Reserve the first slot for player work; acknowledge an
already captured pregeneration result without sampling it twice. Never retain
live chunks or force loads to drain the queue. Freeze admission before draining
still-loaded entries on stop/unload, then checkpoint. Missing/unloaded entries
remain recoverable through normal pregeneration and dirty-cell queues. Tint-only
biome queries and the two-byte tile-header reservation preserve colours and
wire format. A single capture, GC or preemption may exceed the soft budget. See the
[remaining stall investigation](docs/SERVER_STALL_INVESTIGATION_2026_10_10.md).

Atlas progress reports read the maintained completed-chunk count in constant time
at every completion level. Keep missing-sample counts correct for split rim
chunks, snapshot copies, checkpoint repairs, cache loads and invalidations.
The server publishes progress per player. See [multiplayer measurements](docs/SERVER_MULTIPLAYER_LOAD_2026_10_10.md).

The six `6ee5bd56` 1.4 JARs predate this fix and are on publication hold.
Do not reuse their full-suite PASS to qualify replacements.


During a multiplayer transfer keep the interrupted download separate from
the committed cache. Only server-verified canonical groups can skip the
initial stream. Preserve subsequent edits, the ordered revision and final
fingerprint check, the cold fallback and optional-channel compatibility.
Preserve per-group fingerprints through snapshot, invalidation and sliced
checkpoint repair. See [Atlas downloads](docs/ULTRA_ATLAS.md#resuming-a-remote-atlas).

For complete one-block grids the server freezes the page directory and coverage
counters at request time. Later writes must detach shared pages and remain dirty.
Do not recycle this snapshot as a private buffer. Incomplete and coarser grids
still use bounded owner ticks to copy and repair slices. Update the copy's
fingerprint from the samples actually copied. Check both the count and
fingerprint at finalization and during verified reopen. The world-owned
`RingAtlasCheckpointWriter` serializes, GZIP-compresses, replaces and optionally
verifies the file on one worker. Never read the mutable live Atlas from a worker. Reuse the buffer only after its worker completes; at most one snapshot is outstanding; retain newer mutations as a dirty
generation, not queued snapshots. A completed write acknowledges only its captured
mutation generation (network revision alone is insufficient during pregeneration).
Poll worker results on the owning thread. Ordinary completion/cancellation remains
pending until its checkpoint succeeds; only server stop/world unload may block
while draining. Preserve capture freeze, ticket cleanup, failed-write dirtiness,
atomic replacement and same-path ownership until unload succeeds. Keep format 11
and the 200-tick cadence. Large snapshot copies remain an explicit measured cost.
Opt-in `ringworld.atlasSaveTimings` logs phases; `ringworld.atlasCheckpointProbe`
compares the original synchronous codec with the worker against real complete
Atlas data in a separate disposable file. Neither enables itself in normal play.
See [design and validation](docs/SERVER_ATLAS_CHECKPOINTS.md).

## Floating-build Atlas sampling (#257)

The selected omission policy is shared server-side sampling, not a client-only
trial or an extra mesh layer. Both initial capture and dirty-cell recapture use
`RingAtlasSurfaceSampler` / `RingAtlasColumnSurface`: recognized manufactured
intervals at most 64 blocks thick above at least eight air blocks can be skipped,
including stacked layers. Natural and unknown materials are retained. Keep the
normal foliage/water/side-colour/light samplers and the existing single-writer
queue, tile and revision paths. Support edits beneath manufactured tops must
invalidate the column even below the stored face; classify only the top in the
edit hook and leave scanning queued. Do not load neighbours for classification.
Current Atlas disk format is **11**; its derived world hash invalidates format-10
and earlier samples. Cell fields and v4 transport are unchanged. Keep the Python
recovery reader and Java identity goldens aligned. All supported version lines
and both loaders must be tested. See
[`docs/FLOATING_ATLAS_257.md`](docs/FLOATING_ATLAS_257.md) for limits and evidence.

## Nearby block correction (#256)

The owner accepted the minimum-ring trial again on 9 October 2026 and
requested a PR and merge. The accepted four-commit delta from
`codex/nearby-distortion-trial` is integrated selectively; do not merge that
branch wholesale because its other experiments are unrelated.
Nearby block correction is a client/session Display option. As of the owner’s
11 October direction it defaults on and resets to on at disconnect.
`/ringworld distortion on|off|show` and `distance <1–8>` select it live.
Camera Y only translates geometry; keep the fixed visual radius and
vertex-height mapping shared by CPU transforms, culling and all GPU entry
points, including both 26.3 cloud shader names. Preserve the existing
altitude-aware handoff, saved-height wall closure and dynamic cloud policy.
Do not change generation, physical coordinates, server physics or creation
limits to accommodate it. See
[`docs/NEARBY_DISTORTION_TRIAL.md`](docs/NEARBY_DISTORTION_TRIAL.md) for design,
validation and remaining limitations. Development integration is separate
from fresh frozen-candidate release qualification.

## Release-test setup and captures

Release tooling uses `scripts/run_release_full_matrix.py` for serial 60+20+20+40
coverage on Windows/macOS. Independent failures continue, results checkpoint,
and only recognized pre-claim infrastructure failures get two automatic retries.
Same-source resume accepts explicit `--resume-26-1`, `--resume-26-2`,
`--resume-26-3` and `--resume-26-4` aggregates/checkpoints. Validate current source, strict quick
candidate/evidence, manifest digest, production-world inventory and every reused
terminal/artifact hash before skipping any key. Missing/INCOMPLETE keys run;
FAIL keys remain blocked unless the operator explicitly selects
`--retry-failed-fixtures`. Keep original failure records. Completed resumed
coverage is `COMPOSITE_COVERAGE_REVIEWED`, never a monolithic PASS. Older reports
without a manifest digest need the existing manual composite review. Changed
runtime/source needs new candidates; do not reuse the completed Windows 57efcb0
results for later changes. Resume planning and execution must agree exactly.
Every nightly/all-group run emits descriptive timing JSON/Markdown; concurrent
process durations use interval unions and reused time is separate. Do not turn
unmeasured setup/cache speed into a claimed benchmark. Multiplayer/raid prepare
and asset tasks share one Gradle process before unchanged settle/runtime phases.
Navigation fixture diagnostics are bounded and read-only. The dedicated tagged
zombie now reserves MOVE with `RingFixtureNavigationGoal`: a captured native
trace showed random-stroll AI replacing the one commanded route. Keep the
single vanilla `moveTo`, actual natural fold, path completion, arrival tolerance
and timeout. Do not retry paths, teleport the mob, disable all AI or weaken
assertions to make a flaky test pass. This test-input ownership is not a
production navigation change or proof of the older Windows faults' cause.
Pure production-lifecycle tests use actual Creative mode for registered living
players, including replacements after reopen; layout-switch copies use the
existing Spectator safety bridge separately for each server session. Never
revive a dead player or dismiss a death screen. Keep Survival for real combat,
item consumption, sleep damage, death/respawn and ordinary Nether portal waits.
Optional immutable NeoForm seeds still use hash-checked private copies per child.
See `docs/RELEASE_TEST_SPEED.md` and `docs/RELEASE_RUNBOOK.md`.

An authorized release agent must self-correct routine host/harness/tooling
failures within the existing scope: diagnose the actual cause, preserve failed
evidence, repair on a branch, add a regression, validate the failing fixture,
review/merge the tested PR and restart qualification from clean pushed main.
Do not stop for generic permission solely because a source repair is needed.
Follow the autonomous recovery section in `docs/RELEASE_RUNBOOK.md`; preserve
Windows/macOS support, all supported 26.x loader parity, default settles and all
140 full fixtures. Source changes require fresh quick runs and candidates;
host-only repairs do not justify changing pins or weakening gates. Stop only at
a real authorization/security boundary, unresolved diagnosis or owner usage
floor. No uploads without the separate owner publication instruction.


For release agents on either macOS or Windows, follow `docs/RELEASE_RUNBOOK.md`.
Use the same Python coordinators, manifests and test gates on both hosts. Qualification
launches Gradle's checked-in wrapper JAR directly through Java on Windows and uses
NeoForge's installer-generated Windows argument files; never run Unix scripts
there or send dynamic paths through a command shell. Preserve tree-wide timeout
cleanup and the Windows native parent/child probe. Windows static CI is not proof
of full Minecraft runtime qualification. Fresh quick and all 140 full fixtures
remain required, with one clean pushed source and unchanged frozen candidates.

Sanitized child environments must retain Windows `USERPROFILE`, `HOMEDRIVE` and
`HOMEPATH` so nested Python runners can resolve their home and validate caches.
Keep the secret allowlist filtering intact. Treat Windows directory junctions as redirects. Check path components before
resolving them, even for targets inside the same world. Disposable cleanup uses native
extended paths on Windows without changing recorded evidence paths. Preserve
containment, symlink rejection and the retained worldgen source; do not turn
cleanup errors into PASS. The initial native full run found these two harness
bugs after all ten quick cells passed. Fixed runners require fresh qualification;
earlier frozen candidates and failed reports retain their original source identity.

Atlas recovery reports may name the expected Atlas with native relative separators
and a native leading dot (`.\\world\\...` on Windows), as well as the existing
POSIX spellings and exact absolute path. Compare only these explicit spellings;
do not resolve arbitrary report paths or accept traversal/other roots. Keep both
loaders' interrupted/recovery byte-equivalence and identity checks intact.

All Gradle nightly fixtures accept the same hash-checked `--gradle-loom-cache`
seed while retaining isolated writable state. Production projection runs all
four weather/time conditions in one JVM; require every environment completion,
per-view frame metric and screenshot. Wait for async screenshot callbacks before
advancing, and keep visual parity in its own fresh world/session. Retain restart,
recovery, lifecycle, multiplayer gates and documented settle intervals. See
[`docs/RELEASE_TEST_SPEED.md`](docs/RELEASE_TEST_SPEED.md). Partial development
runs remain INCOMPLETE. Final release qualification covers all twelve cells.

## Supported-version parity and release state

**14 October 2026:** The owner-authorized 1.4 replacements from `1533878fe3a6eab7562830b3f39cbd7caae6d46a` are uploaded to CurseForge and Modrinth; all twelve CDN downloads match the six Windows-qualified JARs. Modrinth is listed; CurseForge was Processing at the post-upload check and is set to publish automatically after approval. Ten quick cells passed and all 100 full cases have reviewed composite coverage, with one retained installer failure/retry. Do not label it a monolithic full run. See [publication record](docs/RELEASE_1_4_PUBLICATION_2026-10-14.md) and [final notes](docs/RELEASE_1_4_PATCH_NOTES.md). This supersedes the older 1.4 publication holds below; old source/JAR hashes are historical. Both public descriptions match the current listing template and end with the complete supported command reference. Sodium remains experimental; shader-state improvements do not establish general shader-pack support.


October 10, 2026: six 1.4 JARs from `6ee5bd56c1de8044c658d80d5a0c0f4a9d6c4085`
pass all ten quick cells and 100 complete full-suite fixture invocations. Nothing
is uploaded; owner visuals remain pending. Preserve the clean pushed
`codex/release-1.4-final-candidate` source checkout and canonical staging evidence
for later publication. The later documentation-only record does not alter the
frozen candidates. See [`deploy/qualified/1.4/README.md`](deploy/qualified/1.4/README.md).

For 1.6.1, all four schema 2 manifests pin `candidate_version` to `1.6.1`.
Quick builds one frozen candidate per loader on each group's oldest ABI.
Keep diagnostic build properties separate. See [`docs/JAR_EXPORT.md`](docs/JAR_EXPORT.md)
for eight standalone runtime JARs, frozen qualification across all groups/loaders, explicit
staging `--manifest`, `--config`, `--changelog`, then reviewed publication plans.
There are no implicit 1.1 staging defaults. Upload metadata must match staged
identity/notes, official projects and Fabric API relations. The historical
`stage_modrinth_release.py` CLI is not the current release route; its verification
helpers and optional-package support are still required. Do not delete that
module or make launcher bundles part of normal JAR export. Maven publishing is
unused and removed. Nightly/composite review, owner visuals, eight-file same-source
review, host promotion and CDN verification remain required operator gates.

The 26.3 surface renderer must retain the shared renderer's complete mesh,
texture, worker and lifecycle logic; only its GPU package imports differ.
`scripts/test_minecraft_version_sources.py` checks that parity. In particular,
pass captured saved wall height, style and seed into the full `RingSurfaceMesh`
overload. The legacy overload is not suitable for saved-world rendering.
Seed preview UI is shared; isolate the differing `RandomState.create` APIs in
`RingMinecraftClientAccess.createPreviewRandomState`, using immutable preview
inputs. Do not duplicate the screen to adapt one API call. See the
[review and cleanup record](docs/CODE_REVIEW_DEBLOAT_2026-10-09.md).

Every fix, performance improvement, and feature in a release must work on **all
supported Minecraft 26.x versions**, currently 26.1–26.1.2, 26.2, 26.3 and 26.4,
on both Fabric and NeoForge. The 26.4 group also targets 26.4.1 for qualification.
Keep its 26.4-built pair unchanged across both patches. Test matching game
versions on both ends and only upgrade disposable copies. See
[26.4.1 intake](docs/VERSION_QUALIFICATION.md#2641-patch-intake) for the gates.
Carry this rule forward as new 26.x versions are
added. Version-specific source adapters may differ internally to accommodate
Minecraft API changes; they must deliver equivalent player-facing behaviour.
Do not describe a feature as shared in a future release until its older-line
implementations and both loaders are verified. A fix may be omitted from an
older adapter only with evidence that the underlying failure cannot occur
there, and that exception must be recorded in the release documentation.

The initial 29 September 1.3 release test run was cancelled after finding
that several 26.3 rendering changes had not reached 26.1/26.2. Those changes
are now ported. Six local JARs from repaired source `f1b243af` are staged.
Fresh quick qualification passes on all lines; 26.2 and 26.3 each have a
monolithic 20/20 nightly PASS. The 26.1.x line has reviewed 60/60 composite
fixture coverage, **not** a monolithic nightly PASS: an unsafe survival-mode
test spawn and one Gradle report-directory failure were repaired by targeted
runs on the same frozen JARs. Newer NeoForge loader startup/save/stop smokes
pass on the staged JARs. After the owner's 26.1.1 NeoForge visual check, all
six were submitted to CurseForge and their CDN hashes matched; see
[`docs/RELEASE_1_3_PUBLICATION_2026-09-30.md`](docs/RELEASE_1_3_PUBLICATION_2026-09-30.md).
Earlier pre-parity results cannot qualify these jars.
Track the cross-version implementation and remaining checks in
[`docs/RELEASE_1_3_PARITY.md`](docs/RELEASE_1_3_PARITY.md).

The 1.3 rendering checkpoint: owner accepted the 26.3 terrain-depth and
wall-filtering fixes on 2026-09-26. See `docs/RELEASE_1_3_NOTES.md` for scope,
validation, and remaining real-terrain/Atlas transition work.
Follow-up material work adds 26.3 texture-derived wall colours and Atlas format
10 water coverage (v4 metadata/tiles, still twelve bytes/cell). All six source
build/test cells pass. A 26.3 dedicated pipeline-compile worker passed
32-chunk Fabric and NeoForge cold launches, reloads and normal stops. Final
automated qualification is recorded above. The 26.1.1 NeoForge owner visual
review is complete; separate 26.2 visuals are not recorded.
The owner accepted the wall/water look in clear weather, rain and a temporary
pink resource-pack comparison; that pack was removed. Wall GPU textures now
reuse unchanged inputs, and complete client cache snapshots wait for quiet tile
updates. The approved creation/in-world UI redesign is implemented in the
development branch; see `docs/RELEASE_1_3_NOTES.md` for development evidence.
The earlier 26.3 frozen quick qualification passed both loaders on source `3016a4b`
(`20260926T203515Z-6d299758f87d`). A targeted frozen production-render
slice passes both 26.3 loaders (`20260926T210453Z-752830dc4ca0`), but its
aggregate is intentionally INCOMPLETE because the other nightly fixtures were
not selected. The later final-candidate evidence is in
`deploy/qualified/1.3/README.md`.

Earlier release checkpoint: all six 1.2 jars were submitted to CurseForge and
CDN hashes matched; see `docs/RELEASE_1_2_PUBLICATION_2026-09-20.md`. Modrinth is deferred.

Latest qualification checkpoint: see
[`docs/QUALIFICATION_26_2_CHECKPOINT_2026-08-27.md`](docs/QUALIFICATION_26_2_CHECKPOINT_2026-08-27.md).
Unreleased optional-feature work adds format-4 configurable rim styles,
server-owned visual sky profiles, format-5 saved generation options through
`settings_v6`, and Atlas format 8 mycelium colour correction plus exposed
block-light data. The generation options coordinate Atlas fidelity, add an
Archipelago layout, a continuous river, and opt-in structure density; Climate
Tour is intentionally skipped. The shared
static suite and both loader builds pass 408 unit/parameterized cases each on
the 2026-08-31 audited source. The expanded 19-capture creation/preview
fixture passes both loaders on 26.1.2 and 26.2; owner visual review of the feature presentation
is recorded, while fresh frozen-candidate, multiplayer, and package evidence
remain required before release. See `docs/CURRENT_STATE.md`.
Both 26.2 loaders pass quick qualification on frozen source `1cfac9b`.
The 20-slot nightly coverage is complete as reviewed composite evidence:
16 retained passes plus four targeted repairs, not one monolithic PASS.
All eight copied-world forward-upgrade routes and all four staged server-overlay
startup/normal-stop smokes pass. Later source-ABI fixture and report fixes do
not change the retained runtime jars. Windows package review has owner sign-off
(2026-08-27). Fresh authenticated macOS package smokes pass on 26.1.2 Fabric,
26.1.2 NeoForge and 26.2 Fabric. NeoForge 26.2 also passes after the #234
package-only repair: a native Prism component derived from the SHA-256-pinned
official 26.2.0.69 installer, with no loader downgrade or mod-jar changes.
See `docs/MACOS_PACKAGE_REVIEW_2026-08-27.md` for exact replacement archives.
Static CI is green on Windows/Linux after test-only correction `a2ba721`.
The owner authorized merge/publication on 2026-08-27. PR #232 is merged;
four exact 1.1 jars are submitted to both hosts and all eight CDN downloads
match their approved hashes. Host moderation can still be pending. See
[`docs/RELEASE_1_1_PUBLICATION_2026-08-27.md`](docs/RELEASE_1_1_PUBLICATION_2026-08-27.md)
for current versions, immutable sources, file IDs and limits. The API uploader
still needs a successful CurseForge integration run; these uploads used the
author UIs after API errors, not an unattended pipeline PASS.
Live-world/server changes remain held. Older checkpoints below are
historical provenance, not the current support or publication claim.

Last playable code audit: 2026-07-28, covering the final Minecraft 1.21.11
implementation identified in the private development archive as
`mc-1.21.11-final` at commit `2c98650`. That pre-public ref is provenance only
and is intentionally not present in the clean public Git history.

26.2 port checkpoint (2026-08-27): both loaders compile and pass the exploratory
creation/settings and Atlas UI fixtures, including complete generation and
clean session teardown. Version-owned source adapters preserve the 26.1 ABI;
manifest-derived qualification/staging contracts support separate stable
lines. These development runs are not frozen-candidate or release evidence.
Separate clean quick run `20260827T054844Z-eab4ee8cebfb` on `8048871` passes
both 26.2 dedicated-server cells. Follow `docs/VERSION_QUALIFICATION.md`;
publication and live-server changes remain paused while nightly/upgrade
gates are incomplete.
The subsequent depth audit found that 26.2 reverses the depth buffer. Its
version-owned GPU adapter must use `GREATER_THAN_OR_EQUAL` and the reversed
proxy far clamp, with the active device's NDC range passed in `ModelOffset.z`.
Keep the 26.1 comparison/clamp unchanged. The earlier `8048871` quick jars
predate this correction and are not final rendering candidates.
Corrected quick run `20260827T073004Z-4c80e38c9d6b` on `97654ab` passes both
loader builds and Fabric's strict dedicated smoke. NeoForge's installer fetch
failed with `URLError` before runtime launch; never label that aggregate PASS.
Later quick `083411Z` was cancelled before games, `085115Z` failed Mojang POM
retrieval, and `090236Z` on `7fae756` passed both frozen 338-test builds but
failed Fabric diagnostics on Maven POM `No route to host` errors; no dedicated
runtime launched. Source-world recreation `093000Z` failed at the Fabric
installer's Mojang version-JSON download, before a game launched. The optional
`--gradle-loom-cache` and 13-entry external
runtime byte cache are independently rehashed acceleration only; they never
enable offline mode or establish runtime evidence. See `docs/TESTING.md` for
exact retained candidate hashes and current status. At that checkpoint the
static workflow passed 333 tests; package-pin correction `49c0d53` passed 20
executed package tests (22 total with two expected Windows skips). That
metadata-only package assembly was not an OS/client/server smoke, and
publication was still held.

Current corrected quick `20260827T094338Z-ceae3f67c0d7` on pushed `078b96d`
passes both 26.2 loaders, including strict dedicated startup/clean stop.
Nightly `20260827T100055Z-c2686d8aeaa8` retains four Fabric PASS checks, then
fails during boat fixture setup: 26.2 widens `EntityType.getBaseClass()` to
`Entity`. Fix `cbd0814` validates the actual factory-created instance instead.
The deliberately cancelled NeoForge preparation is the second FAIL; fourteen
checks remain INCOMPLETE. No retry was consumed. Refresh frozen candidates and
local 26.2 packages after this fixture fix; earlier hashes are not evidence for
changed bytes. Target multiplayer before repeating the full matrix. Source-worldgen
`094339Z` passes 26.1 Fabric. `094626Z` hits the 26.1.1 Fabric seam-scan watchdog
while a heavy NeoForge build overlaps; preserve the failure and retest alone.
Controlled serial rerun `095814Z` passes unchanged, supporting host contention.
Serialize heavy builds and worldgen/runtime fixtures on this worker, including
headless fixtures. Never disable the watchdog or relabel a crash as a retryable
download failure. See `docs/TESTING.md` for hashes and exact evidence boundaries.

Active port checkpoint: Minecraft 26.1.2/Java 25 integrated safe-small runtime
gate. The Fabric and NeoForge builds each pass all 338 unit/parameterized
cases. Fabric has completed the client/runtime gates described below. NeoForge
26.1.2.87 on ModDevGradle 2.0.143 reaches `Done` on a dedicated server and has
a client checkpoint: shared client payload/session state, mixins, shaders, and
resources load through NeoForge adapters; its render pipeline registers; and a
copied production 16,384×256 world opens through the integrated server with a
format-3 settings acknowledgement and streaming atlas metadata/tiles. The
`:neoforge:runProductionProjectionClient` copies a named
source save into an isolated run directory, waits for a complete atlas, writes
tangent/handoff/radial captures, records frame pacing, verifies the outputs,
and exits. Its production 16,384×256 noon, dusk, night, and rain runs pass;
settled stages averaged 8.3–10.7 ms per frame. The disposable visual-parity
gate also passes a natural seam view and both textured rims; its refreshed
natural-crossing windows sampled 426 Fabric frames and 428 NeoForge frames,
with one and zero frames over 50 ms respectively. Same-process
layout switching clears stale state, and the production lifecycle passes
Overworld/Nether/End transitions, save/disconnect, and reopen. NeoForge also
passes the production/multi-seed structure matrix, a complete unattended
headless atlas prewarm, and the dedicated two-client seam/combat/block/bed/
death/physical-portal/boat/teleport/reconnect matrix, including destination
water, hostile navigation through the seam, and normalized positive/negative
multi-lap Nether returns with both out-of-band Z directions. The 2026-08-10
alpha-4 integration branch also passes the complete strict matrix on both
loaders with the format-3 noise identity, bidirectional seam placement,
canonical double-chest ownership/recovery, and portal routing fixes present
together. Loader-labelled Fabric
and NeoForge client/server packages, strict jar verification, same-commit
shared-contract comparison, and a real packaged macOS NeoForge client smoke
also pass. The shared GUI-scale-4 atlas map/control fixture passes all eleven
captures and its ordered live-revision probe on both loaders. The shared
menu-only world-creation fixture also passes thirteen footer/editor/error/preset/
confirmation captures across GUI scales 1–4, including a 320×270 logical view,
on both loaders without creating a world. Real graphical Windows runs,
exact-candidate review, and owner release go/no-go are complete. The
expanded shared real-client map/compass fixture also passes on both loaders:
filled-map pixels and player/banner markers cross the seam in both directions,
world-added item frames exercise both sides, scale/lock and banner
removal/restoration pass, and a normal save/disconnect proves raw
client-session teardown before reopening and rechecking persistent state.
Spawn, lodestone, and recovery needles use the nearest periodic target; the
exact-target random-spin assertion reuses one wobble state so its seeded
comparison is deterministic.
Fresh and copied-1.21.11 dedicated servers launch with dimension-owned
storage. A real client completes resource/shader loading, a 100% atlas-backed
ring, tangent/radial captures, two natural wraps, and representative
gameplay/rim probes. The dedicated two-client seam/combat/stateful-block/bed/
death/physical-portal/boat/teleport/reconnect matrix also passes, including
the strict destination-water, hostile-navigation, ordinary survival
Nether-portal delay, and two-client seam thunder/lightning assertions. The
multi-seed worldgen matrix covers all 14 major biome families, deliberate
seam-crossing structures, caves, ores, trees, loot, saved scarce-structure
outcomes, and exact reload evidence. A copied
16,384×256 world now passes the
Overworld/Nether/End transfer, save/disconnect, client-state cleanup, and
same-process reopen gate. Safe-small 6/12/28-chunk and production-size
tangent/radial visual handoff review and repeatable Fabric release staging also
pass. The complete production atlas regression gate passes generation/recovery,
live revisions, layout/lifecycle switching, two-client synchronization, and
resource/frame-pacing review. The P1–P4 topology, worldgen, protocol, and
renderer architecture parents are closed. Optional convenience packaging has
passing macOS in-place, empty-data macOS first-run, dedicated-server, and real
Windows owner smokes. Owner gameplay, visual, Windows, and independent review
gates are complete; matched 1.0 artifacts are published. Broad
compatibility work remains post-release. See
`docs/CURRENT_STATE.md` and `docs/VISUAL_HANDOFF_REVIEW_2026-08-01.md`.
Exact Fabric and NeoForge 1.0 Release files were published to Modrinth on
2026-08-10 from tag `v1.0.0+mc26.1.2` / commit `f3a5ce1`. Matching CurseForge
Release files are submitted and may remain Baking or Under Review; see
`docs/CURSEFORGE_RELEASE.md`. Separate self-updating Fabric and NeoForge 1.0
Windows installers are available only on the unlisted showcase alpha page.
Broad third-party compatibility remains the post-release priority; see
`docs/DUAL_LOADER_STANDALONE_PLAN.md`.
The current dual-loader candidate's validated code baseline is public commit
`967759be872080a72e48bd26f7a97df9ee0a0302`; its exact jar/package hashes,
machine evidence, and remaining human gates are recorded in
`docs/DUAL_LOADER_RELEASE_CANDIDATE_2026-08-08.md`.
The post-gameplay #96 refresh has current Fabric and NeoForge safe-small
6/12/28 tangent, handoff, radial-up, and frame evidence. All NeoForge measured
views completed with zero frames over 50 ms. The exact production 16,384×256
centered projection and server-authoritative seam/both-rim gates also pass on
both loaders. The shared fresh-world chest/lectern/sign/bed/ender-chest/
shulker-box/banner/copper-golem/item/boat/cow/zombie curved-object subset also
passes on both loaders. NeoForge
must queue immutable settings immediately after the play-login packet; its
ordinary logged-in event is after the initial chunk-buffer flush. See
`docs/VISUAL_POLISH_CHECKPOINT_2026-08-02.md`.

For any later Modrinth or CurseForge build, use the fail-closed local staging procedure in
[`docs/MODRINTH_RELEASE.md`](docs/MODRINTH_RELEASE.md). It stages only the
runtime jar and records a checksum plus the exact clean, pushed public branch
revision. It never uploads or changes either listing. CurseForge-specific
manual metadata and dependency rules are in
[`docs/CURSEFORGE_RELEASE.md`](docs/CURSEFORGE_RELEASE.md).

## Codex weekly usage pause

Before substantial RingWorld work and after a long tool-heavy milestone, run:

```sh
python3 scripts/codex_usage_monitor.py
```

Above 5% remaining, `OK` permits normal operation. At exactly 5% remaining or
below, `PAUSE` means pause all RingWorld work: do not dispatch new tasks,
stop active work at the next safe handoff, and do not resume below the
threshold without explicit owner authorization. Do not infer the weekly
allowance from context tokens or a shorter quota window. The optional
five-minute macOS monitor and its non-secret status file are documented in
[`docs/CODEX_USAGE_MONITOR.md`](docs/CODEX_USAGE_MONITOR.md). The secondary
agent uses a separate account and must monitor its own allowance.

## What this project is

RingWorld is a dual-loader mod ported from Minecraft Java 1.21.11. Minecraft
26.1 is the development compatibility floor. The current 1.1 release covers
26.1, 26.1.1 and 26.1.2 with one jar per loader, plus separate 26.2 jars.
Runtime, package review and owner approval are complete; host moderation may
still be pending. Broad mod compatibility and API-publication follow-up remain.
The validated design turns only the Overworld into a finite band:

- canonical X runs around the circumference and is periodic;
- Z runs across a finite width;
- Y remains ordinary Minecraft height;
- the client bends intrinsic X/Y/Z coordinates into a cylindrical image;
- The End and unmarked Nether remain vanilla. A new world defaults to a
  double-wrapped Nether unless the creator switches off Nether torus.
  Preserve the world-local marker and both portal maps on existing saves.

This is an engine-level mod. Both the server and every client need it.

## Licensing and distribution policy

RingWorld is open-source software licensed under the Mozilla Public License
2.0. The authoritative terms are in [`LICENSE`](LICENSE), with practical
distribution guidance in [`docs/LICENSING.md`](docs/LICENSING.md). Never
describe the project or an artifact as MIT, proprietary, source-unavailable,
or noncommercial-only.

- Existing RingWorld source files and modifications to them remain MPL-2.0
  when distributed. Separate files in a larger work may use other licences.
- Redistribution, commercial use, forks, ports, and modpack inclusion are
  permitted subject to the MPL-2.0. Do not add restrictions that contradict
  the licence.
- Every mod jar must declare `MPL-2.0` and contain
  `LICENSE-RINGWORLD.txt`.
- Every outer client or server package must include the current `LICENSE`
  beside its launcher or primary instructions.
- Distribution of an executable must also make the MPL-covered Source Code
  Form available by reasonable means and tell recipients how to obtain it.
- Packaging and deployment checks must inspect the nested RingWorld jar and
  fail if `MIT`, `LicenseRef-RingWorld-Evaluation-1.0`, another stale licence
  identifier, or a missing licence file is found.
- Contributions are accepted under MPL-2.0 subject to
  [`CONTRIBUTING.md`](CONTRIBUTING.md). Do not accept code the contributor is
  not entitled to license, including decompiled Minecraft source.
- MPL-2.0 does not grant rights to project trademarks or branding. Do not
  imply that a fork or compatibility build is an official RingWorld release.

The unintended MIT-labelled 0.1.0 public test bundles were withdrawn on
2026-07-28. Older copies may still exist; do not imply that a new licence
retroactively revokes rights previously granted to a recipient. Likewise,
copies distributed under the former RingWorld Evaluation License retain the
terms attached to those copies; MPL-2.0 applies to repository versions released
under it.

## Minecraft version support policy

26.3 intake is recorded in `config/minecraft-version-matrix-26.3.json` and
`docs/26_3_PORT_STATUS.md`. September 20 fixes adapt the required projectile
collector's surface-hit flag, SkyRenderer's shared RenderPass/DynamicGpuData ABI,
and the shared player-position path used by movement and teleport acknowledgements.
The 26.3 client fixtures must not send a second position packet within one tick.
Both loaders' disposable multiplayer/raid fixtures set `white-list=false`.
Both loaders build with 440 cases and pass the full Atlas UI fixture and
layout switching. Both loaders pass map/compass persistence, curved
objects, the full two-client multiplayer verifier, raid persistence/victory,
large-ring lifecycle, natural seam/both rims and noon/dusk/night/rain rendering.
The copied review world has an old wall panel over the default projection pose;
test-only `ringworld.projectionCameraX=3072` provides an unobstructed upward view.
NeoForge fresh worldgen and all 19 creation-screen captures pass. Final source
regression passes 437 cases per loader on 26.1 and 26.2; Python passes 433 with
two expected skips. Qualification readers now retain format-5 wall/generation
fields, fingerprint v4 and Atlas-9 twelve-byte cells, with real Java hash parity.
The first complete nightly selection stops at production worldgen on both
loaders. The 26.3 fixture now captures noise heights before the combined TERRAIN
stage applies surfaces/carving. A required StructureCheck climate-sampler
redirect fixes guaranteed-monument locating after periodic noise configuration.
Both loaders pass fresh/reload production worldgen with this fix and all six
source build/test cells pass again. Corrected quick qualification
`20260920T104806Z-dd4541a72f59` on `4860724` passes both loaders and their
installed dedicated servers, superseding the `39216e8` candidates. Full nightly
`20260920T110002Z-5afddbba5989` on operator `747c309` passes all 20 gates.
Metadata-equivalent 26.3 release jars and clean packages are staged locally;
both release server overlays pass startup/tick/save/normal-stop smokes. The owner
accepts the older-line source builds and automated tests for 1.2: do not repeat
their full nightly/runtime suites. Final staging and copied-world upgrades remain;
native packaged-client review applies to publishing optional launcher bundles.
See `deploy/qualified/1.2/README.md` for the current release path and unresolved
optional-generation acceptance. No new release is published.
Development runtime passes must not be relabelled as frozen qualification.
Fresh NeoForge configs can emit a nonfatal NightConfig temporary-file watcher
exception; retain this and the measured GPU-upload/frame stalls as follow-ups.
NeoForge 26.3.0.7-beta and ModDevGradle 2.0.147 are now pinned in a pending two-cell
manifest. Keep public support ranges unchanged until qualification passes.
Latest owner direction: skip saved-world upgrade checks and optional launcher
bundles; defer Modrinth and publish six mod jars to CurseForge only. Publication
is paused for the requested Atlas correction: fixed one-block server source,
exactly Low/Medium/High client detail (default/reset Medium), selected on the
RingWorld Map or by slash command. Remove the generation-quality selector and
hide Archipelago; preserve legacy saved IDs without using them for sampling.
Earlier staged/frozen jars predate this correction and must be refreshed.
For the owner's September 20 session, pause at **60% usage remaining**; this
explicit instruction supersedes the normal 5% monitor threshold for that work.

Qualified 26.2 inputs use `config/minecraft-version-matrix-26.2.json`. Derive
candidate identities, ranges, oldest ABI, and cell coverage through
`scripts/minecraft_support_contract.py`; do not add another fixed version
tuple or assume every loader group has three cells. The original 26.1.x
manifest and its historical evidence remain separate. See
`docs/VERSION_QUALIFICATION.md` for the repeatable operator procedure and the
1.1 publication record for current host state. Input manifests are retained
independently of the release record; do not rewrite their historical evidence.

Minecraft 26.1 is the source/build compatibility floor. The 1.1 release is
qualified across all six Fabric/NeoForge 26.1.x cells and both 26.2 cells.
A 26.1.x-wide release must use the exact same jar hash for every tested patch
on a loader; the 26.2 port uses separate artifacts.

Every later stable Minecraft release enters the automated qualification
pipeline described in
[`docs/MINECRAFT_VERSION_SUPPORT_PLAN.md`](docs/MINECRAFT_VERSION_SUPPORT_PLAN.md).
Treat each new stable line as a porting project, pin every dependency, audit
all mixin and shader ABI, use disposable worlds, and require the appropriate
quick, nightly, and release gates before changing support metadata. Snapshots,
pre-releases, and release candidates are unsupported unless explicitly marked
experimental. Never rewrite historical 26.1.2 evidence as broader evidence.

## Loader support policy

For 1.3 onward, public NeoForge jars declare the manifest-derived minimum
loader version with no upper cap (`[minimum,)`); the separate bounded Minecraft
dependency still limits game support. Keep exact build/runtime pins and frozen
qualification ranges in their evidence. Release staging and equivalence checks
use `SupportContract.neoforge_release_range`, not the tested upper bound.

Fabric and NeoForge are current supported loaders. NeoForge has full
graphical, dedicated-server, topology, worldgen, atlas, storage, multiplayer,
and local packaging parity, retained in the current 1.1 release. Future
development must not deepen Fabric coupling. Design new gameplay, topology, persistence,
worldgen, rendering math, protocol models, and tests as loader-agnostic common
code. When a loader API is unavoidable, isolate it behind a narrow platform
adapter and provide, or leave a documented implementation path for, both
Fabric and NeoForge.

In particular:

- do not add Fabric event, networking, path, registry, or entrypoint calls to
  otherwise loader-neutral classes;
- keep wire formats, saved-data formats, coordinate rules, shader contracts,
  and compatibility APIs identical across loaders;
- prefer shared mixins against Minecraft internals when their targets and
  behavior are valid on both platforms;
- put loader metadata, lifecycle registration, payload plumbing, environment
  lookup, packaging, and launch fixtures in platform-owned code;
- add platform-parity tests for any behavior that crosses an adapter;
- document a deliberate single-loader exception before merging it, including
  why shared or dual support is not currently practical.

Dual Fabric/NeoForge support is established for the qualified release lines.
For every future version, require both loaders' client, dedicated server,
topology, rendering and multiplayer gates before advertising that support.

## The invariants

Do not violate these without deliberately redesigning the architecture and
updating all documentation and tests.

1. **The server owns one X plane.** Persistent blocks, chunks, entities,
   tickets, scheduled ticks, and saves use X in `[0, circumference)`.
2. **A client chart is not another world copy.** A client may display canonical
   X=0 as presentation X=`circumference`, but that image is transient and must
   never be persisted or create a second server chunk.
3. **Natural seam travel is a local step.** Crossing the seam must preserve
   velocity, yaw, pitch, camera continuity, vehicle state, and nearby entity
   visibility. It must not use a corrective teleport packet.
4. **Use nearest periodic images for relationships.** Distance, reach,
   queries, raycasts, explosions, AI targets, packet effects, and tracking use
   the shortest X delta.
5. **Canonicalize at ownership boundaries.** Convert presentation coordinates
   when data enters canonical storage or leaves the client. Do not scatter
   `% circumference` through unrelated code.
6. **Gameplay gravity stays vanilla `-Y`.** Intrinsic coordinates make this
   local outward gravity once rendered on the cylinder. There is no radial
   physics rewrite.
7. **Real chunks are authoritative.** The terrain atlas and complete-ring GPU
   surface are visual LOD only. They do not provide collision, entities,
   block interaction, or simulation.
8. **World dimensions are immutable after first Overworld load.** Bootstrap
   config creates `RingWorldSettings`; saved settings win thereafter.
9. **Scope curvature and wrapping to the active dimension.** Keep explicit
   Overworld guards. The only exception is the marked toroidal
   Nether described in [the torus notes](docs/NETHER_TORUS_PROTOTYPE.md).
   Never apply its periods to unmarked saves, the End or the Overworld Atlas.
10. **Normal render distance is intentional.** The discarded forced
    100-chunk experiment caused unacceptable CPU/GPU cost. Do not restore it
    as the distant-visibility solution.

## Coordinate vocabulary

Use these exact terms in code and documentation:

- **canonical coordinate**: the single server/save coordinate, X in `[0, C)`;
- **presentation coordinate/chart**: a nearby periodic image used by a client
  for continuous travel, such as X=`C+2`;
- **intrinsic coordinate**: Minecraft surface coordinates `(X, Y, Z)` before
  visual bending;
- **physical ring space**: the cylindrical 3D embedding used by rendering and
  compatibility helpers;
- **nearest image**: the copy of a canonical X closest to an observer's
  presentation X.

See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for formulas and data flow.

Keep long-trip presentation rebasing client-only. Use whole periods that also
preserve render-grid slots. Shift live state and its previous positions together
at a quiet tick boundary. Never count that origin change as travel or send a
corrective teleport. Check both rider and observer in both directions. See
[the rebase test](docs/TESTING.md#long-trip-client-rebasing).

## Repository map

### Test-world naming

Every world created by development tooling, an automated fixture, or an agent
must have a concise descriptive name identifying its purpose, such as
`RingWorld Atlas Lighting Regression` or `RingWorld Seam Placement Test`.
Never leave project-created saves named `New World` or `New World (n)`. Include
a date or short run identifier only when multiple retained worlds serve the
same purpose.

- `src/main/java/dev/ringworld/world/`: pure geometry, topology, settings,
  validation/cost reports, render profiles, worldgen coordinate transforms,
  atlas format, and sky-cycle math.
- `src/main/java/dev/ringworld/api/`: versioned read-only coordinate/pose API
  and loader-neutral compatibility inventory.
- `src/platform/fabric/java/`: Fabric server/common entrypoint, lifecycle,
  networking, path, command, and discovery adapters.
- `src/platform/fabricClient/java/`: Fabric client entrypoint, networking,
  lifecycle, cache-path, and automated-client adapters.
- `src/platform/neoforge/java/`: NeoForge bootstrap, dedicated-server
  lifecycle, command, and payload-transport adapters.
- `src/platform/neoforgeClient/java/`: NeoForge client lifecycle, payload,
  render-pipeline, cache-path, and diagnostic-world adapters.
- `src/versions/<oldest-ABI>/`: narrow shared-by-loader Minecraft API adapters.
  `gradle/version-sources.gradle` selects the newest reviewed source ABI not
  newer than the requested stable Minecraft version. Selection is not runtime
  support evidence; a later version must still pass the complete qualification.
- `neoforge/`: NeoForge 26.1.2.87 ModDevGradle 2.0.143 Java 25 module and its
  isolated development run directories.
- `src/main/java/dev/ringworld/mixin/`: authoritative server/worldgen patches.
- `src/main/java/dev/ringworld/server/`: lifecycle, canonical entity folding,
  atlas pregeneration, local smoke fixtures, and multiplayer harness.
- `src/main/java/dev/ringworld/net/`: required geometry handshake and atlas
  payloads.
- `src/client/java/dev/ringworld/client/`: client state and automated clients.
- `src/client/java/dev/ringworld/client/mixin/`: presentation packet mapping,
  finite-edge meshing, curved culling, entity/block-entity rendering,
  interaction overlays, shader globals, and sky rendering.
- `src/client/java/dev/ringworld/client/render/`: curved frustum and the
  complete-ring texture prototype.
- `src/client/resources/assets/minecraft/shaders/`: vanilla shader overrides
  and the extended Globals include for terrain and clouds.
- `src/test/`: pure unit tests for geometry, topology, dimensions, rendering
  profiles, atlas, and sky timing.
- `deploy/`: generic client-launcher, dedicated-server, and Modrinth staging
  templates. `scripts/prepare_release_packages.py` assembles optional local
  client/server packages from them; generated archives remain ignored.
- `config/minecraft-version-matrix.json`: pinned Fabric/NeoForge qualification
  cells and publication evidence for the Minecraft 26.1.x support line.
- `scripts/validate_minecraft_version_matrix.py`: fail-closed pure validation
  for version inputs, isolated profiles, states, evidence, and same-jar claims.
- `scripts/run_minecraft_qualification.py` and
  `scripts/minecraft_qualification_model.py`: fail-closed serial Phase 3
  runner/model seam. Dry-run is write-free and `INCOMPLETE`; non-dry runs the
  isolated build/unit, per-cell diagnostic-artifact, and full-loader-triplet
  frozen-candidate adapters. The diagnostic artifact adapter accepts one
  direct runtime jar plus only its canonical Gradle sources sibling below
  `<cell>/build/<loader>/libs`, strict-checks loader/canonical-MPL/build identity, and
  records SHA-256. Frozen preparation builds once from the oldest ABI under the
  run root, retains/re-inspects one MPL-covered candidate, and records one
  path/hash for all manifest-declared cells of that loader. It is not external-runtime
  qualification. Once clean provenance and a complete frozen loader group
  exist, the default runner also installs the external dedicated-smoke bridge,
  lends its held cell lock, and stores a separately schema-validated immutable
  `strict-terminal-evidence.json` before a runtime phase can pass. Partial
  selections stay `INCOMPLETE` without runtime I/O. A failed complete-triplet
  frozen preflight aborts per-cell diagnostics before Gradle work but still
  writes immutable reports with the shared-contract failure and explicit
  aborted phases; partial-triplet diagnostics remain unchanged. The optional
  `--gradle-dependency-cache` is only for a worker-provisioned, already-existing
  external read-only dependency cache. It must be absolute, non-symlinked, and
  outside the checkout, qualification state, and home; the runner passes it
  only as `GRADLE_RO_DEP_CACHE` while retaining each cell's disposable
  `GRADLE_USER_HOME`. It is non-authoritative acceleration, never offline
  qualification or support evidence. Provision it from a compatible Gradle
  `caches/modules-2` tree without lock/cleanup files and do not mutate it while
  a qualification run reads it; the runner rechecks the path at every Gradle
  command boundary but does not trust its contents.
  The isolated wrapper download remains separate and must match the official
  Gradle 9.5.1 binary ZIP SHA-256 pinned in `gradle-wrapper.properties`. A
  worker may provide that exact external ZIP with
  `--gradle-distribution-zip`; the runner rehashes it and exclusively copies it
  into each fresh cell's wrapper store without creating Gradle's `.ok` marker
  or bypassing wrapper verification.
  Current-main combined quick run `20260823T130347Z-a493af8d7261` passes all six
  Fabric/NeoForge 26.1.x cells. Fabric uses one unchanged frozen jar
  (`1fc017289ebcb102d9894ccb16a30a697e03104b5c8165b6799a1496c4486216`)
  and NeoForge uses one unchanged frozen jar
  (`5fd60d12db03386866cc153b7921b180cd1e4a96d4f443443364d04357b56823`).
  These are dedicated-server quick evidence only. Earlier six-cell worldgen
  and interrupted-Atlas-recovery nightly slices also pass with their
  then-current exact frozen jars.
  The six-cell creation/settings UI source-ABI slice passes thirteen captures
  per cell from clean commit `0776154`; it deliberately is not
  frozen-candidate or production-launcher evidence. The matching six-cell
  Atlas UI/client-handshake slice also passes: each patch-specific client
  accepts format 3/mapping 4, produces all eleven captures, and proves normal
  disconnect plus complete session teardown. Complete aggregate
  `20260826T215217Z-68410e5f8e85` retained 55 PASS results. Its sole executed
  failure was a NeoForge 26.1 raid reload harness race caused by observing a
  stale game-log startup marker; four dependent results were left incomplete.
  The operator now waits on a fresh per-phase process log, and owner-directed
  targeted repair `20260827T040412Z-ee7ba84a5b3b` passes that exact raid stage
  on pushed commit `f27a180`. Final reporting must present the retained
  aggregate, repaired raid, and earlier exact-candidate downstream passes as
  composite evidence rather than claiming one monolithic all-PASS invocation.
- `scripts/review_composite_nightly_evidence.py`: read-only, explicit-input
  audit helper for that historical composite. It requires the exact manifest
  cell/fixture keyset, selected quick-run and frozen-candidate bindings, and
  every terminal-hash-bound PNG/log either at its original path or a verified
  retained-artifact mapping. Its reviewed output is release-audit context, not
  replacement runtime evidence.
- `scripts/run_gradle_map_compass_qualification.py`: bounded source-ABI
  gameplay wrapper for the existing map/compass fixture. It requires eight
  captures, both seam directions, persistent map/banner/item-frame state, all
  compass targets, normal disconnect/session clear, and reopen. It does not
  claim production-launcher or frozen-candidate evidence. The six-cell matrix
  passes from clean commit `9015857`; exact run IDs and hashes are in
  `docs/TESTING.md`.
- `scripts/run_gradle_curved_objects_qualification.py`: bounded source-ABI
  wrapper for the existing curved block/entity fixture. It requires one
  disposable world and valid verified far/near captures. It is not frozen-jar
  or production-launcher evidence. All six cells pass from clean commit
  `f9cb4c2`; exact records are in `docs/TESTING.md`.
- `scripts/run_gradle_multiplayer_qualification.py`: exact frozen-candidate
  Phase 4 wrapper for the existing dedicated server plus two real graphical
  clients. It selects one quick-qualified cell, removes checkout classes from
  the loader development classpath, rehashes the retained jar installed in
  all three isolated `mods/` directories, warms assets serially, drives the
  seam/gameplay matrix, stops the server normally, and hashes logs/captures.
  This is exact-patch frozen-jar evidence but not a packaged-launcher claim.
  On an offline worker, `--gradle-loom-cache` may point at an external seed
  containing Mojang's version manifest, the selected patch's version JSON and
  client/server jars, and that version's asset index/objects. The runner
  independently verifies the manifest-bound SHA-1 and size of every copied
  file; it never exposes the operator's normal
  Gradle home. Server shutdown uses authenticated RCON enabled only inside the
  disposable runtime because NeoForge's Gradle launcher does not forward
  standard input to the game process.
  The formal six-cell matrix passes from clean commit `351056c`; exact run IDs
  and terminal hashes are recorded in `docs/TESTING.md`.
- `scripts/run_gradle_raid_qualification.py`: exact frozen-candidate Phase 4
  runner for the two-phase real raid fixture. It launches a dedicated server
  and two graphical clients for arm/save and reload/victory, preserves only
  the disposable world between phases, verifies canonical seam navigation,
  raid/bossbar persistence and client patch identity, and writes hash-bound
  fixture-07 evidence. Run one graphical cell at a time. The formal six-cell
  matrix passes from clean commit `daaa1da`; exact run IDs and terminal hashes
  are recorded in `docs/TESTING.md`.
- `scripts/run_gradle_production_lifecycle_qualification.py`: exact
  frozen-candidate Phase 4 runner for one independently inventoried complete
  16,384x256 format-3/mapping-4 source world. It copies rather than mutates the
  source, launches one real integrated client with checkout classes excluded,
  and verifies Overworld/Nether/End transfers, normal save/disconnect, raw
  client-state teardown, and same-world reopen. Run one graphical cell at a
  time. The formal six-cell matrix passes from clean pushed runner commit
  `d9ae051`; exact run IDs and terminal hashes are recorded in
  `docs/TESTING.md`. A range-wide source must be saved by the oldest target
  patch (26.1); the runner rejects later-save-to-earlier-runtime downgrade
  attempts before copying.
- `scripts/run_gradle_production_render_qualification.py`: exact
  frozen-candidate Phase 4 runner for the complete production Atlas/render
  slice. It inventories one reviewed 16,384x256 source, opens only fresh
  disposable copies, captures tangent/handoff/radial projection at noon,
  dusk, night, and rain, then runs natural seam/both-rim visual parity and
  records all frame logs and PNG hashes. Run one graphical cell at a time.
  The formal six-cell matrix passes from clean pushed runner commit `425cbcf`;
  exact run IDs and terminal hashes are recorded in `docs/TESTING.md`.
- `scripts/run_minecraft_nightly_matrix.py`: dry-run-first Phase 4 coordinator
  for the fixed ordered fixture sequence. With `--execute` it invokes each
  existing isolated operator serially, stops later fixtures in a failed cell,
  continues other cells, and exclusive-creates one aggregate report. A
  partial cell/fixture selection is always `INCOMPLETE`, never a matrix PASS.
  Its production-world input must already be below `dist/qualification`.
  It forwards a recorded 120-second settle interval to each multiplayer
  runner after isolated Gradle preparation/assets and to each raid runner
  both before its arm runtime and between its arm/reload runtimes. Do not move
  these waits ahead of child preparation: retained aggregate diagnostics
  proved that placement does not protect the strict readiness barrier or a
  freshly restarted two-client fixture from sustained host load. After each
  independently verified child result it deletes that child's disposable
  `gradle-home`, `cache`, `build`, and `run` directories. The sole exception is
  a successful worldgen child: retain only its verified original
  `run/nightly/02-worldgen-seam-structures/production/runtime/world` subtree
  for copied-world forward-upgrade qualification, while removing neighboring
  runtime state. Logs, captures, and immutable evidence are retained only by
  their existing hash-bound retention paths. External worldgen and Atlas
  runners intentionally emit `terminal_evidence` rather than `run_id`;
  cleanup must derive their run ID only from the already-contained canonical
  `<version>/<loader>/<run>/<cell>/evidence/nightly/...` terminal path. Never
  skip those external runtimes or trust an arbitrary path for cleanup. Before
  deleting a child `run` tree, copy every terminal-hash-bound PNG and log below
  that tree into `evidence/retained-artifacts`, rehash it, and record the
  retained path in the aggregate. Do not claim captures survive cleanup merely
  because their former paths and hashes remain in a terminal record.
  Every fixture is eligible for exactly one automatic infrastructure retry.
  The accepted classes are the exact pre-game server-readiness timeout
  `timed out waiting for marker 'Done ('` with every recorded claim false, or
  an exit-1 Gradle configuration failure whose bounded stderr contains both
  Loom's exact `DownloadException: Failed to download` setup marker and
  `BUILD FAILED`, with no positive fixture claim. The coordinator cleans the
  failed attempt, waits 120 seconds, records both attempts, and reruns the same
  command. Never broaden this to gameplay assertions, compilation failures,
  crashes, malformed or missing evidence, arbitrary command timeouts, or a
  second retry; those remain immediate fail-closed results.
  Targeted coordinator run `20260826T145215Z-b593bba25512` on pushed commit
  `aa64b3f` passes the previously failed NeoForge 26.1 raid and all four
  formerly skipped fixtures without consuming the retry. It is intentionally
  `INCOMPLETE` because it is a subset; one clean complete aggregate remains.
- The Fabric and NeoForge multiplayer/raid qualification server and client
  runs cap each game JVM at 2 GiB (`-Xms256m -Xmx2g`). Keep those caps
  loader-symmetric: two default 4 GiB client heaps plus a server can exhaust a
  16 GiB qualification host. The multiplayer operator also writes a disposable
  `maxFps:30` cap for both clients before launch; their normal VSync-off 120 FPS
  default can starve the eight-core test server even at a two-chunk view
  distance. It must fail as soon as its server exits instead of leaving
  disconnected graphical clients alive until the outer timeout.
- `scripts/minecraft_qualification_executor.py`: stdlib-only execution
  primitives for held cell locks, contained directories, bounded
  credential-pattern-redacted subprocess logs, process-group timeout cleanup,
  immutable reports, pinned hashes, and strict diagnostic jar inspection. It
  supplies the runner's build and strict diagnostic-artifact primitives.
  Isolated Gradle builds use one worker so dependency resolution does not fan
  out across simultaneous connections on constrained hosts. Its
  external runtime API may reuse only a live runner-supplied lock with the
  exact path and run ID; standalone calls still acquire their own lock.
  `RINGWORLD_QUALIFICATION_DOWNLOAD_CACHE` is an optional worker-provisioned,
  read-only external seed only for exact pinned external-runtime downloads.
  It must be absolute, non-symlinked, and outside checkout/home/qualification;
  use read-only `<algorithm>/<digest>` entries with exact lowercase SHA-1 or
  SHA-256 digests. Each copied seed is independently
  rehashed and a malformed or mismatched seed fails closed.
- `scripts/stage_qualified_release.py --from-frozen` may materialize a local
  public candidate from hash-bound quick frozen jars. It must alter only the
  semantic equivalence allowlist and must record the frozen build's pushed
  commit as corresponding source separately from the current staging operator
  provenance. It does not create runtime evidence or publish anything.
- `scripts/external_runtime_smoke.py`: pure production-style dedicated-server
  plan for the pinned Mojang server, official installer, exact mods inventory,
  safe-small config, launch, markers, and clean-stop contract. It performs no
  I/O or execution.
- `scripts/external_runtime_qualification_adapter.py`: structural bridge from
  frozen/provenance runner inputs to external dedicated smoke and strict
  terminal evidence. It must validate and exclusive-create the raw strict JSON
  record before returning a `PASS` phase, and must re-inspect the retained
  frozen jar before any installer, download, or runtime activity. Preserve the
  Mojang server's declared hash algorithm (currently SHA-1) for pin validation;
  the separate installed-file inventory remains SHA-256. Bind the installer
  download by the reviewed command path/checksum, then carry that reviewed
  loader-specific display name into terminal validation rather than requiring
  one hard-coded label. The terminal schema must independently bind that name,
  URL, checksum algorithm, and checksum value to the canonical manifest cell.
- `scripts/minecraft_nightly_qualification_model.py`: pure Phase 4 contract
  for reusing existing fixtures under one qualification cell. It names no
  executable and must not gain I/O, Gradle, or runtime behavior; a later
  executor must recheck immutable candidate/quick-evidence/production-world
  inputs and exclusive-create every output. The creation item covers settings
  UI only; lifecycle and production rendering both require the immutable
  production-world input. A server fixture owns `runtime/world`, and only
  Atlas recovery may restart its own newly created world.
- `scripts/minecraft_atlas_recovery_qualification.py`: pure Phase 4 evidence
  contract for one clean interrupted headless-Atlas run followed by a clean
  complete restart of that exact disposable world. It models the Java
  schema-2 report exactly and binds it to independent persisted-settings and
  Atlas-file observations; it performs no I/O or runtime work.
- `scripts/minecraft_atlas_recovery_persistence.py`: bounded independent
  gzip/NBT and Atlas-v6 byte parsers for that recovery evidence. It derives
  the Java-compatible unsigned layout/Atlas identities from decoded settings,
  rejects malformed/trailing payloads, and counts durable cells/chunks from
  the Atlas presence map rather than trusting report JSON.
- `scripts/external_runtime_atlas_recovery_plan.py`,
  `scripts/external_runtime_atlas_recovery_executor.py`, and
  `scripts/external_runtime_atlas_stage_runner.py`: the first concrete Phase 4
  external fixture. They bind a validated quick terminal record and retained
  frozen candidate, wait for an independently parsed partial Atlas before a
  normal stop, and require the same checkpoint to advance to a self-halting
  complete restart. Every capture and process log is hash-addressed. Static
  tests use fake local children; they are not a real Minecraft nightly PASS.
- `scripts/run_atlas_recovery_qualification.py`: clean-source operator CLI for
  that first nightly slice. It accepts one canonical cell and one prior quick
  run ID, revalidates the prior strict PASS record and frozen jar, requires the
  current public branch to be clean/pushed under Java 25, and records that
  executor-source provenance before launching the concrete two-stage runner.
  Real Fabric and NeoForge runs now pass all six 26.1.x cells with the
  refreshed frozen jars; retained run IDs and terminal-evidence hashes are in
  `docs/CURRENT_STATE.md`. This qualifies Atlas recovery only, not the rest of
  the Phase 4 nightly matrix.
- `scripts/run_gradle_creation_ui_qualification.py`: pinned source-ABI
  graphical client runner for the existing thirteen-capture creation/settings
  fixture. It uses isolated qualification Gradle, build, and game state,
  selects exact manifest dependencies, and writes immutable log/screenshot
  evidence. It deliberately records `production_launcher=false` and
  `frozen_candidate_jar=false`: official Prism requires a valid account before
  a fresh profile reaches its offline launch path. Packaged-client proof stays
  an authenticated or human release gate; never copy a user's normal Prism
  account data into qualification state.
  Every qualification Gradle command also supplies a cell-contained
  `--project-cache-dir`; an isolated `GRADLE_USER_HOME` alone is insufficient
  because Loom otherwise writes launch configuration into the checkout's
  shared `.gradle` directory.
  It accepts the quick runner's optional reviewed external dependency cache
  and exact wrapper ZIP seed; both are acceleration only and never support
  evidence.
- `scripts/run_gradle_atlas_ui_qualification.py`: matching source-ABI
  graphical runner for nightly fixture 04. It launches the existing integrated
  Atlas map/control workflow with exact cell dependencies, requires its eleven
  captures, one disposable world, complete Atlas, and revisioned placement/
  removal PASS, and records the same explicit non-production/non-frozen
  claims. Run only one graphical cell at a time.
  Each loader run must supply `ringworld.atlasUiExpectedBuildLabel` from its
  selected Gradle release label and artifact version. Do not restore a
  hard-coded published label: qualification builds deliberately use a
  diagnostic identity, and the fixture must independently verify it.
  The fixture also owns `pauseOnLostFocus=false`; its final revision probe
  needs the unattended integrated server to keep ticking after the map closes.
  Its disposable world is the supported Small 2,048×128 preset. Do not widen
  it merely to duplicate worldgen/recovery coverage; this fixture owns Atlas
  controls, progressive rendering, completion, and live revision behavior.
  The six-cell 26.1.x Fabric/NeoForge source-ABI matrix passes from clean
  commit `7a7c044`; exact run IDs and terminal hashes are recorded in
  `docs/TESTING.md`. This closes fixture 04 only and is not packaged-client or
  frozen-candidate evidence.
  The runner now also emits a distinct fixture-05 terminal record after an
  accepted the current-format/current-mapping handshake and normal
  disconnect/session clear.
  Do not count the earlier fixture-04 records as fixture-05 evidence; the
  expanded six-cell matrix still needs a clean-revision rerun.
  Fabric must keep the Atlas fixture exclusive after it invokes Create World;
  before the integrated player exists, the generic `testMode` launcher must
  not race it by creating a second automated world.
- `scripts/minecraft_worldgen_qualification.py`,
  `scripts/external_runtime_worldgen_plan.py`,
  `scripts/external_runtime_worldgen_executor.py`, and
  `scripts/external_runtime_worldgen_stage_runner.py`: the second concrete
  Phase 4 external fixture. It installs three disposable official runtimes,
  runs fresh/reload production worldgen plus seam-crossing and terminal-policy
  seeds, independently parses dimension-owned settings and the existing
  worldgen matrix record, and requires all biome families, structures, caves,
  ores, loot, seam-crossing starts, monument outcomes, mapping 4, and format 3.
  The stage process must self-halt; the runner never sends `stop`.
- `scripts/run_worldgen_qualification.py`: clean-source operator CLI for that
  four-stage worldgen fixture. It consumes a passed quick run and retained
  frozen jar exactly like the Atlas CLI. Patch-cell evidence remains in the
  selected patch directory, while both nightly CLIs locate exactly one shared
  loader candidate below the reviewed quick run's oldest-ABI cell and reject
  zero or duplicate candidates. Stage-process failures write terminal `FAIL`
  evidence rather than escaping as an unclassified traceback. Real Fabric and
  NeoForge worldgen runs pass all six 26.1.x cells with one unchanged jar per
  loader.
- `scripts/minecraft_world_upgrade_qualification.py` and
  `scripts/run_world_upgrade_qualification.py`: Phase 5's fail-closed
  copied-world forward-upgrade contract and operator CLI. They accept only
  `26.1 -> 26.1.1`, `26.1 -> 26.1.2`, or `26.1.1 -> 26.1.2` within one loader;
  revalidate source worldgen and target quick evidence; and never operate on
  the source world. The implementation, static workflow, and all six real
  same-loader forward paths pass; see `docs/MINECRAFT_VERSION_SUPPORT_PLAN.md`.
- `scripts/release_candidate_equivalence.py`: Phase 6's local, semantic
  release-staging guard. It proves a proposed public loader jar differs from
  the frozen wide-range candidate only in its reviewed loader descriptor and
  `ringworld-build.properties` public version/label fields. It is static
  release-equivalence evidence, never runtime qualification. Local
  `1.1.0+mc26.1` candidates now pass this guard against the refreshed combined
  quick candidates; they remain ignored, unstaged, and unpublished.
- `scripts/stage_qualified_release.py`: Phase 7's no-upload staging bridge.
  Planned 1.1 inputs are split between `deploy/qualified/26.1.x-*` and
  `deploy/qualified/26.2-*`; select the matching manifest and candidate group.
  Templates alone never qualify a support claim or authorize publication.
  It consumes a reviewed six-cell quick run and the two equivalent public
  candidates, then revalidates every strict record and emits one ignored
  review directory per loader with the runtime jar, checksums, archive
  inventory, exact source route, host metadata, changelog, and rollback data.
  It has no token, upload, tag, deployment, or listing-mutation interface.
- `scripts/publish_qualified_release.py`: the dry-run-first Phase 8/9 host
  bridge. It plans one exact Modrinth or CurseForge multipart submission from
  the qualified stage without reading credentials. Execution needs an exact
  short-lived owner authorization, clean pushed source equality, and the
  host-specific token environment variable. It can create only a new unlisted
  or manually held file and has no update, delete, archive, promotion, tag,
  server, or deployment path.
- `scripts/external_graphical_creation_ui.py` and
  `scripts/run_creation_ui_qualification.py`: the first production-style
  graphical-client automation slice. It consumes the retained frozen jar and
  selected cell's strict quick evidence, verifies the reviewed Prism 11.0.3
  macOS archive, creates a fresh account-free/offline Prism root below fixture
  01, installs only RingWorld plus Fabric API where required, and drives the
  existing self-halting thirteen-capture creation-settings UI fixture. It
  requires Java 25, bounded launcher/client logs, valid PNGs, exact mod hashes,
  zero created worlds, and immutable terminal evidence. Pure/fake-process
  tests are not a real graphical PASS; run the CLI only on an available GUI
  host and never point it at a normal Prism directory.
- `scripts/external_runtime_executor.py`: isolated external-server executor for
  exact pinned downloads, official installer runs, installed Mojang-server
  identity, exact mod copies, port and marker checks, ordered stop/save/exit
  observations, and immutable local results. The default runner reaches it
  only for a clean, complete manifest-selected loader candidate group and it is never a release
  publisher. It creates the already-validated empty runtime root before the
  official installer; Fabric Installer rejects a missing target directory.
- `scripts/minecraft_qualification_ranges.py`: strict pure parser for the
  reviewed qualification-only Fabric and NeoForge 26.1.x metadata ranges.
- `scripts/minecraft_frozen_candidate.py`: strict oldest-ABI candidate and
  same-file hash inspection. Passing it is declaration/identity evidence, not
  runtime support.
- `scripts/minecraft_qualification_evidence.py`: fail-closed terminal evidence
  schema. A cell cannot claim `PASS` without provenance, command and log
  hashes, installer/runtime inventory, frozen candidate identity, ordered
  runtime markers, clean exit, and same-file group evidence. Its pure external
  adapter cannot manufacture missing evidence from the executor's compact
  result. Safe relative evidence paths permit `+` in versioned artifact names
  while continuing to reject absolute paths and traversal.
- `docs/DIMENSION_SCALING_PLAN.md`: authoritative audit and staged plan for
  removing test-world assumptions from custom dimensions.
- `docs/ATLAS_PREGENERATION_PLAN.md`: planned **Generate Entire Ring** UI and
  extraction of the current atlas scheduler into one resumable service.
- `docs/DUAL_LOADER_STANDALONE_PLAN.md`: approved NeoForge-first execution,
  standalone polish, release, and deferred-compatibility order.
- `docs/ATLAS_FIDELITY_BENCHMARK_2026-08-01.md`: production step 8/4/2/1
  resource comparison and the decision to retain fixed eight-block sampling.
- `docs/MINECRAFT_26_1_PORT_PLAN.md`: authoritative Minecraft 26.1.2 port,
  agent ownership, integration, validation, and deployment plan.
- `docs/MINECRAFT_VERSION_SUPPORT_PLAN.md`: approved Minecraft 26.1 floor,
  26.1.x qualification matrix, rolling stable-version automation, release
  staging, and Modrinth/CurseForge publication plan.
- `docs/MINECRAFT_1_21_11_FINAL_BASELINE.md`: immutable pre-port validation,
  hashes, performance evidence, and protected rollback inventory.
- `docs/MINECRAFT_26_1_COMPILER_BASELINE.md`: historical Java 25/26.1.2
  compiler inventory and the subsequent green build/server checkpoint.
- `dist/`, `run/`, `run-multiplayer/`, `run-atlas-ui/`, `run-creation-ui/`, `run-map-compass-capture/`, `run-headless-prewarm/`,
  `run-raid-seam/`, `logs/`, `.gradle/`, and `build/`:
  generated or local runtime state; all are intentionally ignored.

The complete mixin ownership table is in
[`docs/MIXIN_MAP.md`](docs/MIXIN_MAP.md).

## Build and fast validation

Owner preference: launch automated game clients muted (`soundCategory_master:0.0`
in their disposable `options.txt`). Qualification client tasks now apply this
and hidden windows through `gradle/automated-clients.gradle`; the separate
NeoForge early splash is disabled too. `-PringQualificationBackgroundClient=false`
allows an explicitly requested visible qualification run. Do not change system
audio or normal player profiles to silence development fixtures.

The active port requires Java 25:

```sh
JAVA_HOME=/path/to/jdk-25/Contents/Home \
PATH="$JAVA_HOME/bin:$PATH" \
./gradlew clean test build --console=plain
```

Development artifacts use the configured `mod_version` below `build/libs/`
and `neoforge/build/libs/`. Record the current exact unit/parameterized count
in `docs/CURRENT_STATE.md` after a complete dual-loader run rather than leaving
a second stale count here. A green source build and dedicated-server launch
are not a release gate: required client, rendering, gameplay, multiplayer,
packaging, and staging checks must remain green together.

The NeoForge module uses the same Java 25 toolchain and contract suite:

```sh
./gradlew :neoforge:test :neoforge:build --console=plain
```

Version-matrix work may opt into a disposable Gradle cell with paired
`ringQualificationRoot` and `ringQualificationCell` properties. Both loaders'
build outputs, declared runs, preparers, and verifiers then resolve below that
cell, and `ringQualificationPort` supplies its smoke/multiplayer default. The
root is accepted only below `dist/qualification`. Supplying only one property,
using traversal, or pointing at ordinary development/package state must fail.
With neither property, all historical paths and ports remain unchanged. This
is build isolation, not cross-version proof; a same-jar claim requires one
frozen jar built once against the oldest ABI and then exercised in external
production-style runtimes. The runner's `SHARED_CONTRACT` preflight records
that one frozen path/hash only when a complete manifest-defined loader group is
selected; it never synthesizes the claim from per-cell source builds.
Qualification source-build artifacts must use the diagnostic
`0.0.0-qualification+mc<version>` identity and a qualification release label;
never stage or publish them. The 26.1 and 26.1.1 Fabric and NeoForge beta
source-build cells currently pass 338 tests each, and their frozen-jar quick,
worldgen, and Atlas-recovery gates pass; they remain pending in public support
metadata until the rest of the nightly matrix passes.
An operator may opt into an external worker-provisioned read-only dependency
cache with `--gradle-dependency-cache /absolute/path`; it is rejected if it is
missing, symlinked, or overlaps the checkout, `dist/`, per-cell build/run
state, or the home directory. The cache is passed only as
`GRADLE_RO_DEP_CACHE`; each cell still owns `GRADLE_USER_HOME`, and the runner
never adds Gradle offline mode.
External runtime assembly must use the exact SHA-256-pinned installer in each
manifest cell: Fabric Installer for Fabric and the matching NeoForge installer
for NeoForge. Never count a Gradle development run, Fabric Loader jar, or
NeoForge universal jar as production-style server evidence.

Both loaders now provide several identically named runtime tasks. Always
select the loader explicitly—for example `./gradlew :runServer` or
`:runHeadlessPrewarmServer` for Fabric and `./gradlew :neoforge:runServer` or
`:neoforge:runHeadlessPrewarmServer` for NeoForge. An unqualified task name is
matched in both projects and, with parallel Gradle execution, can launch both
fixtures at once. The NeoForge dedicated launch
has reached `Done` and observed atlas progress. `./gradlew
:neoforge:runProductionProjectionClient -PringNeoForgeProjectionSource="NeoForge Test"`
copies the named ignored source save into an isolated run, waits for atlas
completion, produces tangent/handoff/radial diagnostics, verifies them, and
exits. Noon, dusk, night, and rain pass. The qualified NeoForge visual-parity,
layout-switch, production-lifecycle, stronghold/worldgen, headless-prewarm,
and dedicated two-client gates also pass on isolated fixtures. Local
dual-loader packaging and the packaged macOS NeoForge client smoke also pass;
a qualified `:neoforge:runAtlasUiClient` additionally verifies the shared
pause-menu atlas workflow and all eleven screenshots. Release publication is
tracked under #97; #12, #13, #95, and #96 are complete.

The historical `scripts/stage_modrinth_release.py --loader both --build` checks the active
Java generation, always performs a fresh dual build, pair-validates the known
outputs, writes provenance manifests consumed by optional packaging, and
renders the exact verified public commit URL into every staged public
`PROJECT_DESCRIPTION.md` and `CHANGELOG.md`. It accepts no alternate jar path.
It also verifies the embedded `ringworld-build.properties` identity displayed
by the RingWorld Map, so `release_label` must advance with both loader release
descriptors.
Its historical release metadata separates the shared runtime artifact version
from loader-specific public 1.0 identifiers; never relabel a generic
artifact as a new hosted file outside this fail-closed path.
Keep that fail-closed Java 25 preflight and source-link placeholder validation
synchronized with the active Minecraft toolchain; do not replace its direct
setup error with the compiler failure produced by an older Gradle JVM. The
ignored manifest is not an acceptable sole corresponding-source route.

The frozen 1.21.11 tag uses Java 21 and passes 73 unit/parameterized cases plus
the runtime suites recorded in
[`docs/MINECRAFT_1_21_11_FINAL_BASELINE.md`](docs/MINECRAFT_1_21_11_FINAL_BASELINE.md).

## Local packaged clients

Generated development instances live below ignored `dist/` directories. Do
not record one machine's instance path or save name as a project contract.
Every fixture-created save must use a concise descriptive name as required by
the test-world naming rule above.

Treat all of `dist/` as sensitive local state. A live Prism data directory can
contain Microsoft/Minecraft tokens in `accounts.json`. Never remove `dist/`
from `.gitignore`, stage it, archive it for sharing after login, or print its
credential files.

## Detached storage in the Atlas

Keep the vanilla name fallback in RingAtlasColumnSurface after the sampler's
fluid and tag checks. Test the Y288 barrel row over water on arrival and
again after reload. Preserve supported containers and real inventories.
See [floating terrain samples](docs/FLOATING_ATLAS_257.md).

## Change workflow

**Documentation is part of every change.** For every code, configuration,
protocol, build, test, packaging, deployment, or behavior change, update all
relevant project documentation in the same change. At minimum, check
`README.md`, `AGENTS.md`, and every applicable file under `docs/`. A change is
not complete while its documentation describes the previous behavior. This
also applies to renamed classes, changed constants, new or removed mixins,
altered test commands, known limitations, and rejected or superseded designs.
Keep public GitHub, showcase-site, Modrinth, and CurseForge explanations of
Atlas generation aligned: playable real chunks appear first, the incomplete
ring uses a fogged progressive placeholder, revisions are resumable and
cross-faded, and only verified completion removes the fallback and enables the
detailed mesh. Never promise one fixed generation time.

1. Check `git status` and preserve unrelated user work.
2. Identify which coordinate domain the failing value belongs to.
3. Prefer changing the shared pure helper (`RingGeometry`, `RingTopology`,
   `RingChunkCoordinates`) over adding another local wrap calculation.
4. Inspect every call path on both sides of the seam: server storage, packet
   encoding, client projection, renderer, and reconnect/save.
5. Add or extend a pure unit test where possible.
6. Run the validation appropriate to the current port gate. The active Java 25
   branch requires `./gradlew test build`; runtime-sensitive changes also
   require the relevant isolated server or client launch.
7. For topology or packet changes, run the two-client multiplayer harness.
8. For rendering changes, launch a real world and inspect upward views, the
   live/LOD handoff, the seam, both width rims, day/dusk/night, and movement
   frame pacing.
9. Update the appropriate file under `docs/` in the same change.

Mixin method descriptors on the active branch target unobfuscated Minecraft
26.1.2. A Minecraft, mappings, Loader, Loom, ModDevGradle, or API upgrade is a
porting project: follow the version-support intake, audit every injection
target and shader ABI, and run the required matrix rather than only changing
version numbers.

## Current implementation cautions

- The [orbital title](docs/ORBITAL_MENU.md) uses a fixed local preview.
  Preserve normal game actions, the original menu and the bypass for
  automated clients. Keep the menu client-only. Use no external music.
- Atlas staging buffers and CPU images retire on the serial surface worker.
  Never release GPU resources there. Preserve the order of abandonment,
  staging close and the next build on reload or disconnect.
- Generated industrial sea lanterns are independent of material rolls.
  Match them on the distant walls, preserving inverse light coverage
  through mips without changing the final opacity of the walls.

- Keep the session-local Sky fade option off by default. When enabled on
  Atmosphere, use the same smooth exposure for fog colour and sky extraction.
  Preserve camera fluid, darkness and non-Overworld guards. See
  [Sky fade](docs/HORIZON_259.md#optional-sky-fade).

- RingWorld's Atmosphere backdrop matches fog to the live sky colour at every
  height (#259), not only near wall tops. Skip flat upper/lower sky discs and
  sunrise/sunset fans in both sky adapters; do not restore the lower-disc draw. Preserve fog distances, fluid and special darkness
  fog, and null-geometry
  Nether/End behavior. `RingHorizonCaptureClient` is an opt-in, muted disposable
  fixture; see `docs/HORIZON_259.md` for evidence and limitations.

- `/ringworld lod` is client-side on both loaders. Its Lowest-to-Max choices
  are `RingLodQuality` display budgets, not saved `RingAtlasFidelity` IDs.
  Preserve the server source Atlas; derive lower-resolution immutable snapshots
  on the texture worker and cap textures to the device limit. Texture and mesh
  must consume the same derived snapshot. Clear pending GPU builds when the
  local choice changes and reset the choice on session teardown.


- Staged seed-preview jobs use `ExecutorService.submit` and cancel their own
  interruptible `Future` on unload/completion. Preserve the cancelled/identity
  publication guards. `CompletableFuture.cancel(true)` does not stop an active
  supplier, and manually interrupting a retained pool thread can hit the next
  world. `:runPreviewHandoffClient` and `:neoforge:runPreviewHandoffClient`
  exercise a disposable Medium/Very-high to Small/Very-high transition; run
  them serially and retain logs/captures before repeating a loader run.

- During a progressive Atlas download keep the two crossfade textures separate. Compare the incoming rows of every mip with the contents of the GPU target being reused, including revisions skipped by that target. Release the spare once the completed crossfade or an idle partial stream no longer needs it. Include both inner rim sample footprints in the mesh key even when top and side colours match.
- Overworld scheduled tick membership queries use the same canonical X as writes. An unavailable dirty Atlas sample waits for a full chunk capture or the final shutdown drain. Let the owner poll and retire a failed checkpoint before retrying a shutdown save.
- The complete-ring renderer accepts a current-world zero-cell or partial Atlas
  as soon as its identity metadata arrives. Missing cells use an opaque,
  deterministic world-hash fallback with smooth generated-terrain palette propagation;
  progressive updates use source-resolution textures, one reference-height
  mesh, and curved temporary returns at both inner rim faces,
  then verified completion performs one upgrade to the expanded texture and
  detailed terrain-height mesh. The partial ring starts under an 0.88-strength
  progress haze which reaches exactly zero at completion, and the temporary
  returns use their out-of-range V marker to select cobble/moss shading rather
  than sampling the terrain palette. Later complete-atlas revisions refresh the
  texture, but rebuild that detailed mesh only when the immutable build
  snapshot's surface-height fingerprint changes. Session disconnect/settings
  handlers must still clear the static GPU texture and mesh, and the renderer
  must reject absent, corrupt, or wrong-world atlases. Completion must remove
  every fallback pixel and temporary return. Each new incomplete texture keeps
  the prior GPU texture for a 750 ms shader cross-fade; session teardown must
  close both textures.
  Fabric disconnect callbacks may arrive on a network thread, so they must
  enqueue cache saves and GPU teardown onto the client thread. Failing to clear
  that state lets a newly created world display the previous world's ring.
- `NoiseBasedChunkGenerator.iterateNoiseColumn` is the shared vanilla
  base-height/base-column path used to anchor structures before their chunks
  exist. Canonicalize its X argument exactly once at that method boundary
  before vanilla derives cell/cache/interpolation positions, and run its
  `NoiseChunk` construction under the same `RingNoiseSamplingContext` as real
  terrain whenever the generator has Overworld geometry. Do not patch
  individual structures or let this path use a raw alias or flat router:
  villages and other surface structures then choose a Y that disagrees with
  the cylindrical terrain below them. Leave Overworld Z and the unmarked
  Nether and End paths vanilla. Marked Nether noise wraps both axes.
- Terrain-noise mapping is a persisted worldgen identity. Saved settings
  formats 1 and 2 must upgrade to format 3 with `LEGACY_AXIAL`; only a fresh
  format-3 world may select a persisted annular mapping. Mapping 2 preserves
  the first annular implementation for existing saves, and mapping 3 retains
  its exact alpha-4 terrain. Fresh worlds use `ANNULAR_COMPLETE_V2` (4), which
  additionally transforms vanilla's direct `BlendedNoise` sampler; omitting
  that leaf produced the reproducible X=16383/0 wall in an uploaded mapping-3
  save. It also maps vanilla surface-rule, badlands, frozen-ocean, and
  carver-seed coordinates. The annular transform uses
  `(R+Z)sin(theta),(R+Z)cos(theta)` and removes the legacy quarter-ring
  Jacobian collapse. Keep mapping selection identical across biome, density,
  cave/aquifer/ore, and base-height paths; include it in the settings
  handshake, layout fingerprint, generator cache key, and atlas world hash.
  Never silently migrate an existing world's mapping or accept an atlas from
  the other mapping.
- Curved clouds are fragment-clipped in intrinsic Z at the two inner rim-face
  planes published in `RingWorldAtmosphere2.zw`. Those planes currently derive
  from `RingGenerationBoundary.RIM_THICKNESS`; future wall-style settings must
  change the shared bound calculation rather than hard-code shader coordinates.
- Atlas tile application is idempotent. Duplicate dirty tiles must not advance
  the client render revision, force another cache save, or rebuild the complete
  texture/mesh. Only the actual incomplete-to-complete transition bypasses the
  normal publish/save coalescing windows. Incomplete visual updates publish at
  most once per second. A genuinely changed complete atlas publishes after
  three quiet seconds or at a ten-second maximum delay; the later ordered
  revision commit saves durable cache state but must not request a second
  identical render build.
- Complete-ring texture pixels, relief, mips, and `NativeImage` levels are
  prepared asynchronously from `RingTerrainAtlas.snapshot()`. The render
  thread alone validates world hash/geometry/revision and uploads the result.
  Snapshot capture assigns the explicit no-detail height-fingerprint sentinel;
  only the existing texture worker may scan a complete atlas to resolve the
  detailed-mesh fingerprint. Partial builds must return the sentinel without
  scanning heights.
  Session clear must invalidate the build generation and close both completed
  and abandoned images; do not sample the mutable live atlas on that worker.
- `GuiMixin` owns the small top-left incomplete-Atlas progress label. It derives
  whole-percent progress from the current client Atlas, never from server job
  state, obeys Hide GUI, and must render nothing once the Atlas is complete.
- Atlas format 6 adds a durable monotonic surface revision. Tiles never commit
  that revision individually: `terrain_atlas_revision_v1` arrives only after
  all preceding tiles for the batch. Complete clients stay subscribed after
  their initial transfer. Reconnect cache reuse requires exact world hash,
  geometry, completeness, and revision; a mismatch receives a full snapshot.
- `LevelMixin` observes successful server `Level.setBlock` mutations and only
  enqueues canonical atlas cells. `RingAtlasPregenerationService` remains the
  sole writer, processes at most 64 recaptures per tick, and collapses more
  than 4,096 exact pending cells into tile work. Do not sample inline in the
  mixin or create another edit listener/writer.
- Issue #69 retains one supported eight-block atlas sample step. Finer 4/2/1
  candidates multiply production cells and cold tile traffic by 4/16/64 while
  leaving the capped GPU texture and mesh unchanged. Do not make the step
  adaptive or configurable without matched visual evidence plus a persisted,
  versioned identity and deliberate cache rebuild.
- `RingAtlasPregenerationCursor` is shared, loader-neutral traversal state for
  the future atlas service. It is X-major, derives finite Z from
  `RingGeometry.minChunkZ()`, resumes from present atlas cells, and never uses
  a power-of-two shortcut for canonical X. Keep scheduler, command, lifecycle,
  and loader concerns out of this model until the service extraction lands.
- `RingAtlasPregenerationService` is now the only server-side writer after an
  atlas loads. Its state transitions, future consumption, capture, dirty-tile
  publication and job state run on the server thread. Checkpoint snapshots
  are captured there; serialization and verification run on the persistence worker. Handles enqueue off-thread control requests; do not mutate the
  atlas from the Fabric adapter. Retain a selected canonical chunk until a
  full result is captured, including retry/cancel/unload paths, or a failed
  future can skip terrain permanently.
- Minecraft 26.1.2's `ServerChunkCache.getChunkFuture` blocks through
  `managedBlock` when entered on the server thread. Atlas generation must use
  `RingAtlasChunkRequest` with `addTicketAndLoadWithRadius`: retain its unique,
  non-persistent loading ticket until the completed chunk is sampled on a
  normal service tick, then release it. Shutdown and level-unload callbacks
  must instead cancel/release an outstanding request without resolving its
  loaded-result supplier: the chunk cache may already have evicted that result.
  Leave the selected cursor unadvanced and checkpoint only captured atlas
  cells, so resume safely retries any missing chunk without logging a false
  runtime failure. Do not restore a direct end-tick
  `getChunkFuture(..., FULL, true)` call or the rejected worker-entry
  workaround; its one-tick vanilla ticket can expire before FULL.
- A terminal atlas job is replaceable only after it owns no outstanding
  `RingAtlasChunkRequest`. An ordinary consume-side ticket-release failure
  deliberately leaves the request attached so `consumeFuture` can retry
  `close()` on later ticks. `/ringworld atlas start`, the map control, and any
  other `pregenerate` caller must fail with actionable feedback while that
  retry is pending; never install a replacement job and orphan its ticket.
- `-Dringworld.headlessPrewarm=true` is an explicit dedicated-server-only
  adapter mode. It suppresses normal background autostart, safely replaces
  only the unstarted config-disabled `IDLE` handle, rejects joins, and waits
  for the service's verified atlas completion before normal world save, atomic
  JSON result write, and halt. SIGTERM writes `INTERRUPTED` after checkpoint;
  the Gradle wrapper, not Minecraft's process exit code, converts a non-
  `COMPLETE` terminal report to failure. Use only `run-headless-prewarm/` or a
  separately prepared disposable runtime directory; never open a copy source.
- Fabric `ServerPlayConnectionEvents.JOIN` listeners are array-backed and keep
  running after an earlier listener disconnects a rejected headless-prewarm
  join. `FabricRingWorldServer` owns that rejection and its message;
  `RingWorldNetworking` must independently recheck headless admission and
  return before settings, handshake, or atlas work. Do not duplicate the
  disconnect or assume it short-circuits later JOIN callbacks.
- NeoForge headless admission is owned by `NeoForgeHeadlessPlayerAdmission`
  at the cancellable `PlayerList.placeNewPlayer` method head, before vanilla
  creates the play listener or buffers its first packet. The rejection uses
  the existing configuration listener for its disconnect reason. It must
  never reach the later settings send, handshake tracker, atlas metadata, or
  ordinary logged-in event. Keep the event check only as a defensive fallback;
  moving rejection back to `PlayerLoggedInEvent` leaks the initial RingWorld
  protocol sequence before the join is denied.
- An explicit headless launch can reject an ordinary copied Overworld before
  `ServerLevelEvents.LOAD`, while `ServerLevel` attaches its tick schedulers.
  That narrow constructor-tail bridge writes `REJECTED` evidence with
  unavailable identity sentinels, then rethrows the unchanged settings error.
  Do not let the invalid world continue with bootstrap geometry or add hot-path
  topology exceptions to mask this intentional rejection.
- Initial spawn selection is the one creation-time bootstrap geometry use: it
  runs before an Overworld has saved settings and delegates finite-Z clamping
  plus final saved-X canonicalization to loader-neutral `RingSpawnBounds`.
  Vanilla's post-sampler safe-spawn spiral can cross either seam, so normalize
  every `RespawnData` result at that final ownership boundary, not merely the
  sampler suggestion. Keep it scoped to first-world creation; saved-world
  runtime logic must never read bootstrap geometry.
- Runtime block entities are owned by canonical server positions even when a
  neighbour traversal reaches them through X=`-1` or X=`C`. Limit
  `LevelChunkMixin` to server Overworld X and marked Nether X/Z. Client
  chunks key block entities by presentation coordinates. Require the exact
  physical owner chunk before repairing a saved alias. Canonicalize the `LevelChunk`
  block-state and block-entity map arguments before vanilla creates, reads,
  removes, or serializes an entry; do not patch individual double-container
  blocks. Saved chunk post-load must retain a raw periodic alias until the
  canonical/alias collision decision is made: a lone alias is repaired to its
  canonical owner, while two distinct inventories remain independently
  recoverable and emit an operator warning. Make this decision only after all
  direct saved entries are known, and reserve a canonical pending-NBT key
  before promoting an alias. Save and removal lookups must preserve both live
  and still-packed exact aliases; serialized entry order must never choose
  which inventory survives. Never silently merge or delete either inventory.
- Ordinary Nether-to-Overworld portal routing normalizes the vanilla-scaled
  target at `PortalForcer`: X wraps onto canonical storage, Z clamps to a
  portal-safe creation anchor, and lookup queries the adjacent X images before
  creation. Do not move this correction to the final entity transition; that
  would still search or create at a raw multi-lap/exterior coordinate. Keep
  unmarked Nether and End `PortalForcer` behavior vanilla. Marked saves
  rotate portal targets and look up both periodic axes in the Nether. Keep
  absolute exit positions canonical without folding relative axes.
- The world-creation editor must retain its unsaved field and monument draft
  across Minecraft `init()` rebuilds, including GUI-scale and window-size
  changes. Its automated fixture must wait for each asynchronous screenshot
  write callback before mutating widgets or resizing again; otherwise a valid
  capture can contain glyphs from two UI states. Keep the 320-by-270 Large
  preset capture because it exercises the longest live metric and warning
  lines at the supported compact size.
- `ring_surface.vsh` deliberately clamps only far-out proxy clip-space Z while
  preserving X/Y/W. Minecraft's level far plane is derived from chunk render
  distance and clips most of a production 16,384-block cylinder, especially
  in the tangent/along-ring view. Do not remove this as redundant sky code or
  replace it by globally increasing render distance/far depth. Re-run both the
  tangent and radial-up projection captures after changing projection,
  celestial render order, or the proxy pipeline.
- Settings payload identifiers are wire-layout-versioned
  (`settings_v6`/`settings_ack_v3`). The S2C identifier advanced when rim and
  sky fields were added; the unchanged acknowledgement codec retained its
  identifier. Never append or reorder codec fields while
  reusing an old identifier; old clients crash on unread bytes before a useful
  rejection can be sent. Advance the channel generation and keep the
  `RingProtocolIdentityTest` expectation synchronized.
- `ClientPlayNetworkHandlerMixin` `HEAD` packet modifiers execute before
  vanilla's packet-thread guard. They must return the original packet when the
  client is off-thread and let the queued game-thread replay perform chart
  projection. Never read mutable player/level/chart state from that first
  network-thread invocation.
- The mandatory play handshake is exact-version and exact-required-channel,
  not feature-bit negotiation. `RingHandshakeTracker` gives each join 300
  ticks to acknowledge, gates every RingWorld request, treats duplicate
  acknowledgement idempotently, and clears on disconnect. Keep its state
  loader-neutral and server-thread-owned; never let an atlas request bypass it.
  NeoForge payload entrypoints must call `IPayloadContext.enqueueWork` before
  they inspect players, mutate handshake/atlas/session state, disconnect, or
  send a response; the main-thread registrar is an optimisation, not this
  ownership boundary.
- Atlas-generation payloads are separately versioned (`atlas_pregen_*_v1`).
  Preserve their explicit action/state wire values and complete immutable
  status snapshot; never append to atlas/settings codecs. The pause-menu map
  is Overworld-and-acknowledgement guarded, non-pausing so integrated-server
  generation continues, read-only for non-owners, and clears its status/toast
  state on disconnect or layout switch. Server adapters must rate-limit
  observers to 20 ticks plus transitions and recheck every control request on
  the server thread.
- Shareable launcher templates live in `deploy/client/`. Fabric and NeoForge
  use separate managed Prism instance IDs. Every launch must refresh only that
  instance's RingWorld jar and, for Fabric, Fabric API while preserving
  accounts, saves, options, resource packs, local configuration, unrelated
  mods, and unrelated instance settings. The macOS launcher may
  change only Java selection keys after validating an executable as Java 25;
  its search locations must remain portable and credential-free. When Java 25
  is absent, preserve Prism automatic selection. Test both paths with an
  isolated `HOME`, plus fresh and in-place upgrade paths, before publishing.
- Optional packages must be built with `scripts/prepare_release_packages.py`
  from either the legacy format-2 clean-dual-build stage or the format-1
  qualified stage. Never restore free-form jar or source-revision inputs. The
  builder emits no web content and has no publish/deploy path. The staging
  tool alone renders public release text: both description and changelog
  templates must carry exactly one source-link placeholder, never a hard-coded
  GitHub commit/tree/blob URL or short/full SHA. Keep reproducible ZIPs and
  checksum manifests under ignored local staging only.
  A format-1 qualified stage requires its reviewed qualification
  manifest and an explicit same-loader runtime cell, from which package pins
  are derived; the assembly rewrites only its temporary Prism component profile
  and copied operator text. Never feed it a hard-coded 26.1.2 component profile.
  If Prism lacks the qualified NeoForge version, `--neoforge-installer` may
  generate a native custom component only from that cell's SHA-256-pinned
  official installer. The helper does not run or bundle the installer, and
  must preserve exact versions and official hashed downloads. Keep the nested
  import ZIP, macOS/Linux/Windows managed-patch copy/retirement paths, package
  manifest hashes and tests synchronized. Never silently downgrade a loader.
- `/ringworld atlas status|start|pause|resume` controls background pregeneration.
- `/ringworld atlas recolour` refreshes existing land and water Atlas samples from live
  or already-saved full chunks, with one read in flight. Preserve cell coverage,
  dimensions, lighting and the existing storage identity for colour-only updates.
  See [Operations](docs/OPERATIONS.md) for progress and restart behaviour.
  Pause is process-local and does not alter immutable saved layout.
- Atlas format 8 retains format 6's exposed top-face height,
  texture-luminance-corrected, biome-tinted colour from the actual highest
  surface block at eight-block source resolution, plus the durable surface
  revision used for reconnect validation. Format 7 corrects mycelium colour;
  format 8 adds the exposed 0–15 block-light value used by the restrained
  nighttime Atlas-light presentation. `ChunkAccess.getHeight`
  already returns that block's Y; subtracting one samples dirt beneath grass.
  Dedicated servers do not load Minecraft's grass/foliage colormap textures,
  so their zero tint lookup must fall back to the sampled block's map colour;
  otherwise a freshly pregenerated remote atlas is mostly black.
  The client adds relief shading and a filtered mip chain, but the expanded GPU
  image remains a visual approximation rather than captured block geometry.
- The active live/LOD handoff is a broad shader cross-fade: proxy opacity starts
  at 68% of view distance and is effectively opaque by 98%. Profile 9 uses
  cubic coverage in `material.glsl` from 90% through 102% so the
  earlier sky-pass proxy is actually visible through opaque chunks. Terrain
  contrast is intentionally stronger than the older fog-band design. Keep both
  shader curves, local rim exclusion, and transition tuning together. All
  adapters share `RingSurfacePixels`. Preserve the exact Medium sample centres,
  independent light byte and general fallback for scaled textures.
- `RingRenderProfile` is the authoritative source for live dither, proxy
  alpha/detail distances, `C/2` clamping, and GPU texture/mesh budgets. Cloud
  fade still combines vanilla cloud range and circumference in its shader;
  avoid introducing another copy of the terrain handoff percentages.
- The active surface shader binds Minecraft's live lightmap as `Sampler2` and
  uses its full-skylight/no-block-light texel for atlas albedo. Do not restore
  the old scalar nighttime floor: it left the proxy bright green while live
  terrain received RGB night exposure. The Atlas light layer is deliberately
  coarse: it shows exposed surface illumination, not exact lamps, transparent
  propagation, or live block geometry.
- The active sky has no shadow slabs. `SkyRenderingMixin` changes both vanilla
  `30.0F` sun half-width constants to `RingSkyCycle.SUN_HALF_WIDTH` only during
  the fixed RingWorld redraw, and replaces that draw's dynamic colour with the
  smooth global `SunVisual` phase. The old twenty-panel design survives only
  in `docs/SUN_RENDERING_SNAPSHOT_2026-07-26.md`.
- The fixed sun uses Minecraft's original celestial sprite. Do not add a
  global `assets/minecraft/textures/environment/celestial/sun.png` override
  unless a future design explicitly calls for custom art; the abandoned
  containment-array experiment made the small sun visually busy.
- Structure placement and arbitrary third-party mods have not received broad
  seam coverage. Coordinate-sensitive mods, renderers, gravity systems, and
  chunk internals are likely incompatible.
- Raid support keeps saved raid centres, POIs, wave positions, and chunks
  canonical while projecting only transient queries and path targets to their
  nearest periodic images. `ServerWorldMixin`, `RaidsMixin`, `RaidMixin`,
  `PathfindToRaidGoalMixin`, and `RaiderMoveThroughVillageGoalMixin` form one
  contract; keep `RaidsAccessor` read-only and update them together. The
  opt-in two-phase `RingWorldRaidSeamTest` saves a real first wave, then
  restarts to prove restored state, natural raider folding, victory, and Hero
  of the Village. The 2026-08-02 Fabric and NeoForge runs completed both
  phases with `[raid-seam] PASS`; keep those two-loader results as the minimum
  evidence when changing raid or POI behavior.
- Compatibility contract/API version 1 is documented in
  `docs/COMPATIBILITY.md`. Keep `RingCompatibilityContract`, the Fabric probe,
  `fabric.mod.json`'s `ringworld:compatibility_api`, public API documentation,
  and tests synchronized. Detection logs high-confidence unsupported mod IDs;
  it must not silently claim that unlisted combinations are supported.
- Package and Modrinth staging must reject a jar whose
  `ringworld:compatibility_api` metadata differs from the Java contract. The
  Windows launcher/update path has a real-Windows CI fixture, but that fixture
  uses a harmless Prism stand-in and is not graphical Minecraft evidence.
- New-world strongholds carry a saved guarantee bit into both the placement
  state and noise generator. After vanilla builds the complete piece graph,
  `StrongholdStructureMixin` applies the smallest X/Z translation needed to
  keep the terrain-adjusted bounds inside canonical X and finite Z. At the
  supported 128-block minimum width, the full optional graph can be wider
  than finite Z; fit the inflated portal-room bounds instead, preserve the
  graph translation, and allow only optional branches to meet the rims. Never
  restore the former exception that crashed chunk generation, and keep the
  creation editor's visible Small-is-experimental/mining advisory. Keep the policy
  flag `volatile`: generation runs on worker threads. Missing-policy legacy
  worlds must remain untouched.
- Compatibility work moves the complete render layout/profile into the private
  176-byte RingWorld UBO. Keep its std140 field order, allocation and consuming
  shaders synchronized, while preserving vanilla Globals and its publisher.
  The released 1.4 baseline still uses the historical extended Globals layout;
  do not confuse development validation with qualification of that release.
- The dedicated multiplayer clients must not connect before
  `Minecraft.isGameLoadFinished()`. Joining during the initial resource
  reload can run leaf display ticks against unprepared particle sprites.
- `:runLayoutSwitchClient` opens two existing saves in one JVM and stops after
  logging its result. Its default `different-layout` expectation checks a
  geometry change; `same-geometry-different-seed` additionally requires two
  complete, distinct atlas identities/content fingerprints and raw GPU/session
  teardown between same-size worlds. Keep it non-destructive: it may save
  normally, but must not move players or edit terrain.
- Outbound block-use packets must canonicalize the clicked block and translate
  the hit vector by the same whole-chart offset. Never wrap the hit vector
  independently: an east-face hit at `X=C` belongs locally to the canonical
  block at `X=C-1`, and wrapping only that vector makes vanilla reject the
  interaction as impossibly distant.
- `:runProductionLifecycleClient` first copies a named production save into its
  own ignored run directory. Its test-only coordinator must use the 26.1
  `TeleportTransition` API, stay separate from smoke/layout-switch/multiplayer,
  and leave the source save untouched. The client, not the coordinator, owns
  non-Overworld inactivity and exact restored-layout/atlas assertions. Let
  Minecraft's integrated-server disconnect path own saving; never call
  `MinecraftServer.saveEverything` from the render thread.
- The Fabric `:runProductionProjectionClient`, `:runProductionVisualParityClient`,
  `:runLayoutSwitchClient`, and `:runProductionLifecycleClient` preparation
  tasks must clear old run evidence, and each runtime task must retain its
  fail-closed verifier finalizer. The projection verifier decodes all three
  selected-environment PNGs; visual parity requires all three views and a
  nonzero seam-motion frame record; layout and lifecycle verify their exact
  terminal marker and copied save. Keep `verifyFabricRuntimeGateContracts`
  attached to `check` so missing, failed, and corrupt fixture evidence cannot
  silently pass after build-script changes.
- `RingWorldCreationScreen.extractRenderState` must not call a background
  extraction method. Minecraft 26.1's
  `Screen.extractRenderStateWithTooltipAndSubtitles` already owns the frame's
  single legal menu-blur pass. The public presets are Small 2,048×128,
  Medium 16,384×256, and Large 32,768×512. Keep all eight base equation lines
  (plus Small's experimental advisory) visible at the automated 320×270
  scale-4 view, keep the five-error state legible, and disable the monument
  toggle below its 160-block usable minimum. Cost emphasis must use
  `RingDimensionReport.hasHighGenerationCost()` because the general warning
  list also contains apparent-width/sky-composition advisories.
- New worlds persist `RingStructurePolicy` with the mandatory stronghold bit.
  A missing policy identifies an older world and deliberately retains its
  previous vanilla structure placement. Do not infer or enable the guarantee
  from geometry alone; that silently changes an immutable existing world.
- The optional ocean-monument request is also new-world-only. Policy format 2
  persists `PENDING` and then one terminal `SATISFIED` canonical candidate or
  typed `UNSATISFIED` result before structure generation. Bind only the exact
  built-in structure-set/structure holders, keep the 64-block seam/rim
  envelope, and never recompute or move a saved result after a datapack change.
  Candidate selection and both monument biome gates must use the generator's
  periodic climate sampler; `RandomState.sampler()` is flat. Forced placement,
  locate, references, and reload must remain canonical and use no alias chunk.
- The reusable multiplayer fixture must clear stale automated boats, wait for
  both clients to acknowledge the new boat before moving it, detect folds by
  periodic motion rather than a one-block sample window, and compare explicit
  return positions and teleport targets independently of the current
  presentation chart.
- The reusable multiplayer fixture must also clear saved rain/thunder before
  it starts and wait for both clients' target interaction chunk before placing
  the cross-seam test block. Its terminal gate requires the ordinary survival
  Nether-portal wait and an actual lightning entity observed by both seam-side
  clients; do not replace either with a direct-transition-only assertion.
- Keep its cross-seam explosion inside the deterministic seam-wrapped glass
  cell; do not restore arbitrary natural-terrain destruction, which once
  amplified cold item/falling-block tracking. Preserve the read-only
  `multiplayer-cold` phase telemetry and independent post-End readiness window
  before weather. Neither may load chunks, clear ordinary entities, weaken the
  watchdog, or alter production scheduling.
- Outside-building (#255) delivers nearby exterior chunks within the normal
  periodic view-distance window, independently of the saved placement toggle.
  Natural generation outside the finite Z band remains void; Atlas coverage
  stays finite. OFF rejects new player block/bed/direct bucket placement but
  retains existing blocks, collision and entity visibility. The default-on
  saved policy is separate from immutable geometry/Atlas identity. Commands
  use `/ringworld building outside on|off|show`; the World page uses an
  acknowledged, fingerprint-bound, server-permission-checked request.
  Keep the #254 exterior entity fallback limited to compiled-section culling;
  retain frustum/distance tests and first-person self-hiding. See
  `docs/OUTSIDE_BUILDING_255.md` and `docs/OFF_RING_ENTITY_VISIBILITY_254.md`.
- The vanilla entity loop's asynchronous simulation graph can retain the old
  side of a natural seam crossing. `ServerWorldMixin` first checks the
  canonical graph key, then falls back only to non-spectator players within
  the configured nearest-periodic chunk distance. Do not broaden this into
  global forced ticking or replace the configured simulation distance with a
  hard-coded radius.
- `PersistentEntitySectionManager` seam load requests must call
  `ensureChunkQueuedForLoad` directly. Routing that request through
  `updateChunkStatus` can downgrade an already-`TICKING` seam chunk to
  `TRACKED`, intermittently freezing items, projectiles, and mobs just after
  X folds through zero.
- A mob fold must shift its active navigation path, target, and raw-coordinate
  stuck/timeout caches by the exact canonical X delta. Recomputing only the
  target leaves the old-chart path behind and can stop navigation at the seam.
- `RingRenderProfile` visual-policy version 5 owns the live/proxy/detail
  transitions, reveal, haze, and local cloud fade. Keep Java profile fields
  and the private RingWorld uniform block synchronized. The 2026-08-01
  6/12/28 review retained its deterministic interleaved-gradient dither; an
  unordered pixel-hash experiment produced worse salt-and-pepper grain and was
  rejected. Profile 5 also raises the circumference mesh cap to 2,048 so the
  16,384-block default retains the atlas's eight-block height spacing; do not
  reduce it to the old visibly faceted 512-segment production mesh without a
  replacement visual/resource review.
- `RingSurfaceMesh` owns the shared atlas mesh lattice. The builder emits a
  triangle list. GPU pages use compact 16-bit indices when they fit and
  save space, with raw triangles as the fallback. Every repeated interior
  boundary vertex must originate from that same lattice sample. Keep the
  physical X=0/C position exact while retaining distinct U=0/1 texture
  coordinates at that periodic seam, and preserve the focused
  production/safe-small continuity tests when changing mesh layout, height
  sampling, or triangle order.
- Partial-atlas revisions reuse the reference-height mesh. A complete-atlas
  revision always refreshes changed texture pixels, but it rebuilds the
  terrain-height mesh only when the surface-height fingerprint changes. Keep
  `RingSurfaceMeshRefreshPolicy` and its tests synchronized with renderer
  resource lifecycle changes; stale geometry under a height-changing texture
  creates false terrain edges. `RingSurfaceBuildSnapshot` owns the immutable
  atlas content and height fingerprint for each asynchronous texture result:
  build any matching mesh from that returned snapshot, never the possibly
  advanced live atlas. Its two-argument capture constructor must remain O(1)
  beyond the already-created atlas snapshot: it records
  `NO_DETAILED_HEIGHT_FINGERPRINT`, and the worker resolves a real fingerprint
  only for complete content.
- Cloud base is synchronized as saved wall top plus eight blocks through
  `RingCloudBounds.baseHeight(minY, savedWallHeight)`. Both the CPU cloud renderer
  (`render` on 26.1/26.2, `prepare` on 26.3) and GPU Globals must use that value;
  a shader-only height correction leaves vanilla face selection at the wrong
  altitude. Do not reintroduce a literal Y=104. Curved Fancy cells retain both
  caps because distant cells can bend above an eye which is above the near
  deck. Fast clouds keep their existing single double-sided face. Invalidate
  the mesh when switching between curved and vanilla face policies. See
  `docs/CLOUD_ALTITUDE_268.md`.
- The active local development geometry is the safe-small 2,048-by-416 preset
  (128 by 26 chunks). The retired 1,600-block circumference is not safe across
  the complete vanilla build height: with `SURFACE_Y=64`, its physical centre
  lies near Y=318.65. It may appear only as a retired deployment/rollback note
  or a required validation-failure fixture. The public server also uses the
  safe-small 2,048-by-416 preset as of 27 July 2026.
- The production/default geometry is 16,384-by-256 (1,024 by 16 chunks). Width
  256 is intentional: the formerly default 4,096-block band looked too broad
  in the sky. The power-of-two circumference is exactly 32 region widths,
  2,048 source-atlas columns, and four blocks per capped proxy texel. Existing
  saved worlds remain immutable, and the 15,552-by-4,096 layouts in historical
  validation evidence are not current defaults.
- The local visual harness reads `testViewDistanceChunks` (2–32) before
  reducing to six chunks for seam/rim traversal. Use 6/12/28 for the safe-small
  capture matrix. It derives capture pitch from the physical target surface;
  do not restore a fixed pitch. If pregeneration is disabled and no complete
  atlas cache exists, its 600-tick timeout skips only the LOD image; do not
  count that case as visual LOD evidence.
- Through C=4,096, its accelerated second-circuit middle uses a 4–8 block
  circumference-derived step in a high flight lane. Larger matrix cases sample
  the far-side chart with an explicit setup teleport. Both actual seam
  approaches still run at 0.25 blocks per tick at Y=120; keep setup and
  assertion roles separate when changing test timing.
- `RingVisualParityCaptureClient` records frame pacing only from the rendered,
  armed natural seam approach through its post-crossing settle. Both loader
  finalizers require a nonzero record but intentionally impose no fixed frame
  budget; the raw average, maximum, and over-50-ms count are release evidence
  to compare on the actual target hardware.
- `ChunkBuilderBuiltChunkMixin` bypasses vanilla's eight-neighbour
  mesh-readiness check only for chunk rows outside the finite Z band. Removing
  that exception makes genuine rim blocks collide but remain invisible;
  broadening it to interior neighbours risks meshing incomplete chunks.
- `ChunkRenderingDataPreparerMixin` deliberately disables vanilla smart
  six-face section occlusion only in the RingWorld Overworld. The flat
  visibility graph can hide sections that cylindrical rendering bends back
  into view. Curved frustum and render-distance culling must remain enabled to
  bound the performance cost.
- `LivingEntitySleepingPositionMixin` maps only the local client's replicated
  sleeping `BlockPos` to its nearest presentation image. Bed positions remain
  canonical in synchronized entity data, saves, and all server logic. Do not
  replace this with a server-side sleeping offset or map other entities' beds:
  vanilla's client callback, wake-up, orientation, and bed-existence paths
  must all use the same nearby local copy.
- `ServerPlayerSleepMixin` replaces only the private vanilla bed-reach box in
  the RingWorld Overworld with the equivalent nearest-periodic X test. It also
  realigns the connection movement baselines after the server moves a player
  into a sleeping pose. Keep the bed position canonical, retain vanilla Y/Z
  limits, and do not apply either path in Nether or End. Vanilla deliberately
  wakes a saved sleeping player while loading `ServerPlayer`; the multiplayer
  regression therefore requires reconnect beside the canonical seam bed with
  matching Overworld geometry, loaded-bed state, and X/Y/Z proximity, then
  starts a second sleep before testing damage wake. A missing reconnect must
  still hit the ordinary bounded fixture timeout.
- Filled-map pixels, player/banner/frame decorations, and spawn/lodestone/recovery
  compass targets use their nearest periodic X image only in the RingWorld
  Overworld. Banner/frame positions and compass tracker targets remain
  canonical saved data; vanilla map centres remain one immutable saved
  reference (which may be seam-equivalent to C after vanilla grid rounding).
  Do not create another saved map copy or extend this slice to the locator bar
  without a separate audit.
- `RingMapCompassCaptureClient` is the loader-neutral real-client acceptance
  fixture. It covers bidirectional seam pixels/decorations, real world-added
  item frames on both sides, scale/lock, seam-banner removal/restoration, and
  a normal save/disconnect/reopen before rechecking map, frame, and compass
  persistence. Its disconnect gate reads raw geometry/camera/atlas state,
  atlas-control state, and complete-ring GPU ownership rather than relying on
  an absent client level. Its exact-target check must reuse one compass wobble
  state so independent random offsets cannot make the seeded comparison
  probabilistic. Run `:runMapCompassCaptureClient` and
  `:neoforge:runMapCompassCaptureClient` separately: the unqualified task name
  is ambiguous in the multi-project build. Its mixin invoker is test plumbing
  only and must not become production compass logic.
- The reusable multiplayer harness waits for both real clients to report a
  fully loaded world before setup teleports. Its night fixture advances the
  26.1 `WorldClock` monotonically to the next 13,000-tick phase; rewinding to
  absolute day-zero time makes reused-world bed tests nondeterministic.
- The opt-in Atlas-concurrency multiplayer gate adds a startup-stability
  barrier after both client-ready reports: require 100 consecutive server
  intervals at or below 100 ms, fail closed at 60 seconds or 1,200
  observations, then retain the original 100-tick Creative-to-Survival dwell
  before arming seam movement. Keep the `maxRemoteStep <= 1.25` assertion and
  client self-stop behavior; the corrected fresh Fabric and cold NeoForge
  concurrent runs passed this gate on 2026-08-08.
- Its disposable Fabric and NeoForge preparation tasks share
  `ringMultiplayerCircumferenceBlocks`, `ringMultiplayerWidthBlocks`, and
  `ringMultiplayerWallHeightBlocks` (safe-small defaults: `2048`, `416`,
  `160`). Circumference and width must meet the normal minimums and be
  16-block aligned; wall height must be at least 32. With atlas concurrency
  enabled, the verifier must match every logged total against `(C / 8) *
  (W / 8)`, not merely a fixed safe-small count. Rerun the server with
  `-x prepare...` only to resume the ignored disposable world without erasing
  it; do not use that escape hatch for a changed geometry.
  Fabric defaults this fixture to port 25568 and NeoForge to 25566; preserve
  their loader-specific port properties so independent Gradle invocations do
  not collide silently.
- Its extended water fixture seals a two-cell trough, clears canonical X=0,
  places the only source at C-1, and must assert water at X=0 on both server
  and clients. Observing C-1
  only re-observes the source. The historical 2026-08-01 dedicated evidence
  predates this destination assertion and must not be described as its pass.
- Its extended hostile-navigation fixture clears and bounds a short ground lane,
  removes only entities carrying its dedicated navigator tag before reuse, and
  requires a persistent Zombie to complete vanilla navigation from C-5 toward
  X=2, finish its path within the target tolerance, and fold naturally into
  canonical low X. It has no client visual
  assertion and needs a fresh dedicated run before being claimed passed.
- Rigid models submitted outside the terrain shader must use
  `RingObjectTransform`: embed the anchor with `toCameraLocal`, then rotate
  the model into that anchor's tangent frame. `EntityRenderManagerMixin` and
  `LevelRendererMixin` deliberately share it. A flat camera-relative
  translation makes chests, lectern books, breaking overlays, and outlines
  rise out of curved ground as the player approaches.
  Outlines and mining overlays also apply `tangentScale` after rotating, so
  their width follows terrain at the target height; block entities and entities
  retain their rigid model scale.
- The frozen 1.21.11 Mojang baseline targeted the unnamed
  `ServerLevel.method_31420` entity-tick lambda. Minecraft 26.1 exposes the
  same call inside named `ServerLevel.tick`; the active mixin targets `tick`
  and must not regress to a synthetic or optional target.

The detailed current status and open risks are maintained in
[`docs/CURRENT_STATE.md`](docs/CURRENT_STATE.md).

## Definition of done for risky changes

A topology/rendering change is not done merely because Minecraft launches.
Completion means:

- canonical storage never creates an X chunk outside the one circumference;
- two players can see and affect each other through the seam;
- natural crossing has no camera pop or corrective position packet;
- movement is smooth at ordinary render distance;
- chunks, light, biomes, blocks, sounds, particles, and entities remain on the
  same presentation chart;
- save/reconnect, explicit teleport, death/respawn, and vehicle correction do
  not retain a stale chart;
- real terrain and the distant ring remain aligned while looking upward;
- the unmarked Nether and End remain unchanged, and marked Nether transfers
  retain both canonical axes and persisted links after restart;
- unit build and relevant integration tests pass.

- For a warm Atlas join, check the cached sample content as well as layout, sampling step and revision. Two copies of one save can have different terrain at the same revision. Keep cache reads sparse and share empty pages. Preserve the eight-tile budget for ordinary streams, live changes and repairs. Complete dense cold joins can also use bounded optional batches of initial tiles with application receipts. Keep snapshots ordered ahead of subsequent edits. Retry the ordinary stream on missing or rejected receipts.
- Client Atlas cache writes must remain off the render thread. Queue immutable snapshots with captured paths through the single RingAtlasCacheWriter; preserve per-path coalescing, final disconnect snapshot ordering, and shutdown draining. Worker completions must not mutate a later client session. Do not reintroduce forced synchronous saves on every revision commit.

- Atlas finite terrain edges need side-material closure above the rim. The wall
  crest is a bounded, shared height field from captured style/seed decay; wall
  colour mips stay opaque because decay is carried by geometry. Keep the nominal
  wall top aligned and derive the exterior bottom as top minus the saved world
  wall height. Inner faces retain local terrain bottom bounds to avoid occluding
  distant valleys. Positive outer Z is maxWidthZ + 1, the real block-face plane.
  Do not add a distant underside or screen-space proxy dithering. See
  `docs/ATLAS_WALL_CLOSURE_264.md` for regression and native capture evidence.

- Detailed Atlas steep-face UVs deliberately select an upper sample; geometry continuity tests must still compare exact physical positions. Gentle UVs and periodic wrapping remain unchanged. Keep rim bottom heights local to each segment and width edge: a global minimum can make distant wall faces cover the terrain in the sky pass.

- Atlas proxy depth writes must remain enabled, with the version-owned forward/reversed comparison. Keep the proxy's smooth alpha fade and fade window-space depth from the backend far plane to actual surface depth with opacity; discard fully invisible fragments before depth writes. Adding a second screen-space dither mask to the proxy caused visible flicker; the existing live terrain dither remains unchanged.

- Atlas/live terrain coverage includes canonical vertical separation as well
  as periodic intrinsic horizontal distance. Vanilla section traversal has a
  vertical view-distance limit; a horizontal-only proxy mask leaves holes below
  high cameras. Material/detail distances remain horizontal. Keep matching
  shader varyings on both resource ABIs (including 26.3 OIT passes), normal
  section budgets and backend depth ordering. See #266 and
  `docs/ATLAS_ALTITUDE_HANDOFF_266.md`.

- Atlas format 10 carries representative side colours and authored water coverage through snapshots, v4 metadata/tiles, disk, and local LOD downsampling. The existing byte packs block light in its low nibble and water coverage in its high nibble; never read the full byte as light. Account for twelve bytes per cell and invalidate older caches. Read side material from the sampled column. Across chunk edges, use a known Atlas height or an already resident chunk to estimate exposure. Preserve foliage/fluid colour and avoid neighbour loads. Distinct side-material changes must invalidate the mesh because steep faces carry this colour in existing GPU vertices.

- Atlas surface jobs now prepare geometry and native vertex bytes on the serial surface worker using the same captured snapshot as texture pixels. Keep all GPU calls on the render thread and close packed/native data on stale, failed and abandoned results. Capture world/quality/wall inputs before scheduling. Do not reintroduce live client-state reads in worker texture/mesh preparation. GPU upload and owner-thread snapshot copies remain measured stutter sources; preserve >=16ms diagnostics and do not equate worker completion with hitch-free frame pacing.

- Client LOD commands are `low`, `medium`, `high`, `ultra`. Medium remains the default.
  Ultra subscribes to optional live surface coverage only on supported worlds.
  Keep extra coverage out of RWAT files. Test a same-height under-canopy edit,
  the negative-X wrap, late packets and remote joins. See docs/ULTRA_ATLAS.md.
  Server sampling is fixed at one block. Keep the four-level command tree
  identical on both loaders and avoid rebuilding an already selected level.
- Lithium's `mixin.ai.poi.tasks` redirects collide with RingWorld's periodic
  POI lookup. Preserve the matching `lithium:options` overrides in Fabric and
  NeoForge metadata; do not resolve the collision by dropping seam semantics.
- `SectionOcclusionGraph.initializeQueueForFullUpdate` takes Camera in 26.1 and
  BlockPos in 26.2. #255 removes the finite-band queue seed clamp so exterior
  cameras seed their own delivered chunks. Keep curved frustum culling and
  normal view distances; retain real-client checks on both ABI lines.
- A surface build may publish a coherent revision older than the newest received
  tiles, provided it advances the displayed revision and still matches the
  world and session/quality generation. Requiring equality with every live tile
  update starves slower initial meshes during large Atlas downloads. Never mix
  that captured texture with live mesh data or allow displayed revisions to
  move backwards; retain the dedicated publication-policy tests.

## In-game wall preview packaging

The 30 shared selector previews under `textures/gui/wall_samples` are compact
384x213 indexed PNGs (256 colours). Keep website originals separate. Regenerate
with `scripts/wall_samples/compress_previews.py` (Pillow); the capture packager
also uses this helper. Retain PNG because NativeImage validates its header, and
verify the shared compact assets in every supported loader/version JAR. See
`docs/WALL_PREVIEW_COMPRESSION_260.md` for size measurements and native decoder checks.

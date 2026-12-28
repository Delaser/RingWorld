# Adding a Minecraft version

For releases from 1.3 onward, all supported Minecraft 26.x lines and both
loaders must provide equivalent player-facing fixes, performance improvements
and features. A new version-owned adapter is acceptable only for an API
difference; it is not permission to omit behaviour. Qualify every supported
line after a parity-affecting change. The initial 29 September 1.3 release run
was cancelled for this repair, and its old evidence cannot qualify the changed
jars. A fresh full suite is authorized; upload awaits visual approval. See
[the 1.3 gate](../deploy/qualified/1.3/README.md).

Current execution status and exact candidate identities:
[26.2 checkpoint](QUALIFICATION_26_2_CHECKPOINT_2026-08-27.md).
Both loaders now have complete 26.2 composite nightly coverage, eight passing
copied-world upgrade routes, staged packages and passing server-overlay smokes.
Packaged-client review and owner release approval are complete.
The [1.1 publication record](RELEASE_1_1_PUBLICATION_2026-08-27.md) lists the
eight verified host downloads and remaining moderation/API-automation limits.
Use the [owner handoff](RELEASE_1_1_OWNER_HANDOFF.md), not an older staging directory.

The current retained 26.1.x composite evidence review is recorded in
[QUALIFICATION_REVIEW_2026-08-27.md](QUALIFICATION_REVIEW_2026-08-27.md).

Each stable Minecraft line has a pinned qualification manifest. The original
`config/minecraft-version-matrix.json` covers 26.1, 26.1.1, and 26.1.2;
`config/minecraft-version-matrix-26.2.json` supplies the qualified 26.2 inputs.
Manifests remain immutable qualification inputs; current host release status
is recorded separately in the publication record.
Neither adding a manifest nor compiling changes public support claims.

26.3 development checkpoint: both loaders build with 440 passing Java cases
and pass the full Atlas UI fixture. The two pending cells in
`config/minecraft-version-matrix-26.3.json` now pin Fabric and the published
NeoForge 26.3.0.7-beta runtime with ModDevGradle 2.0.147. The complete manifest
can plan dual-loader qualification; development runtime passes do not qualify
its frozen candidates. Current qualification readers target settings format 5,
Atlas format 9 (twelve bytes per cell), and fingerprint version 4. They decode
persisted wall/generation options and preserve those fields across reloads and
forward upgrades; the production reader also binds the Atlas hash to those
settings. Older saved option omissions use the runtime codec defaults.
See [26.3 port status](26_3_PORT_STATUS.md).

## 26.4.1 patch intake

The [December 17 hotfix](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-4-1)
is a stable Java 25 target in the [26.4 manifest](../config/minecraft-version-matrix-26.4.json).
It adds two pending cells with isolated ports 26411 and 26412. Fabric Loader
0.20.1 uses API 0.170.1+26.4.1. NeoForge 26.4.1.7-beta supplies its own
installer and universal JAR. Both builds retain Loom 1.19.7 and ModDevGradle
2.0.150. Both loaders must use matching game downloads and build inputs for
each patch. The Java workflow compiles and tests each of these four cells
with its own game and loader pins. It does not exercise a frozen JAR.

Use the [Mojang version metadata](https://piston-meta.mojang.com/v1/packages/9e644161ef390571bf01f72f722d6a428aedbbfd/26.4.1.json)
to verify the game files. World data advances from 5136 to 5141 and the network
protocol from 778 to 779. Use matching game patches for multiplayer. Upgrade
disposable copies only, in the forward direction. Check saved terrain heightmaps,
precipitation, maps, portal links and player edits after a clean stop and reopen.
Keep the original saves and their Atlas files intact.

The two clients have identical shader resources, pack versions 104.0 and
129.0, and a shared 26.4 source adapter. The optional Iris compile dependency
follows the game's major and minor version. This says nothing about runtime
shader-pack compatibility. Check the hotfix's rendering changes in motion,
including entity visibility, camera field of view, and terrain at the Atlas
transition. The earlier Fabric train and conductor controls used development
metadata and provide no NeoForge or release qualification.

Use the [release runbook](RELEASE_RUNBOOK.md) with the existing 26.4 manifest
path and group name. The complete quick run must build one JAR per loader on
26.4 and exercise each unchanged on both patches. The frozen Minecraft ranges
are `>=26.4 <=26.4.1` on Fabric and `[26.4,26.4.1]` on NeoForge. Retain the
tested NeoForge bounds `[26.4.0.0-beta,26.4.1.7-beta]` in frozen evidence.
An ordinary development build still names exactly its own patch. A prior
two-cell report cannot qualify this four-cell manifest. Require all 40 full
fixtures for this group, including multiplayer and native rendering, before
advertising the added patch.

## 26.4 build preparation

The pending [26.4 manifest](../config/minecraft-version-matrix-26.4.json)
pins the December 8 release for both loaders on Java 25. Minecraft reports
world data version 5136, protocol 778, data pack 129.0 and resource pack 104.0.
The Fabric and NeoForge cells use ports 26401 and 26402 respectively.
[Mojang release notes](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-4)

The existing Loom 1.17.21 fails during game setup when reading Mojang's
suffixed LWJGL versions. The port branch uses Loom 1.19.7 and the hash-pinned
Gradle 9.8.0 distribution. Iris 1.12.3 for Fabric supplies the shared
compile-only renderer classes for both loaders. NeoForge Iris compatibility
requires its own runtime check when a matching release is available.

To reproduce the first source compile on Windows, run from the port checkout
with Java 25. The POSIX wrapper accepts the same arguments.

```powershell
.\gradlew.bat --continue :compileClientJava :neoforge:compileJava `
  -Pminecraft_version=26.4 -Ploader_version=0.20.1 -Ploom_version=1.19.7 `
  '-Pfabric_api_version=0.169.3+26.4' -Pneoforge_version=26.4.0.0-beta `
  -Pmoddevgradle_version=2.0.150 '-Pmod_version=1.5.0-dev+mc26.4' `
  -Prelease_label=development
```

The December 10 Windows development build passes 554 Java tests per loader.
The sparse 26.4 adapter inherits unchanged 26.3 sources. It accounts for the
new density-volume order, chunk-cache overload, packed terrain vertices,
render-pass depth attachments and serializable command arguments.
The 26.3 on-demand shader worker workaround is unnecessary here:
26.4's `PipelineCache.get` finishes a cache miss directly without submitting
it to the chunk worker pool.

Packaged Fabric and NeoForge dedicated servers started a disposable safe-small
world, accepted a flush and stopped normally. Both development clients passed
the 26-capture creation-settings check and the in-world Atlas check, including
background generation, pause/resume, cancel/retry, completion and a revisioned
block edit. The packaged NeoForge server logged diagnostic appender errors
while probing the unavailable BSD and Linux Netty transports on Windows.

On product commit `2015b28`, Fabric and NeoForge also passed the copied-world
projection check on the GTX 1080 Ti with the stock Vulkan backend. Both loaded
the same retained 26.1 production save, published a complete 4,194,304-cell
Atlas, and saved all twelve tangent, handoff and radial-up views across noon,
dusk, night and rain at 16 chunks. Minecraft 26.4 can return early from
`SkyRenderer.prepare` when its flat sky occluder is absent. RingWorld prepares
the Atlas on method entry so that this vanilla path still draws the ring.

The per-line nightly coordinator validates the inventoried copy of the retained
26.1 production world and plans ten fixtures per loader and patch when passed
`--manifest config/minecraft-version-matrix-26.4.json`. Executing this plan
requires a real quick-run ID for the reviewed source and frozen JARs.
The development runs above precede strict quick and full qualification.

The 26.4 integration of MacBook commit `745cf74` includes the shared water
handoff, periodic C2ME chunk keys, structure rim checks and locator waypoint
changes. Both loaders pass 555 Java tests and their packaged dedicated servers
accept a save, flush and normal stop. With Fabric C2ME 0.4.2-alpha.0.159,
the seed-297 Atlas reached 262,144/262,144 cells. Gold and diamond seam markers
were readable at their canonical and wrapped positions after a restart. All
3,840 populated Overworld chunks had canonical X coordinates.

Eight-chunk shallow-water captures cover both stock loaders and both Sodium
0.9.4 clients. Each recorded six views through submersion, resurfacing and a
resource reload. Sodium 0.9.4 moved the terrain bind-group layout into
`SodiumTerrainPipelines`. The 26.4 adapter registers the shared RingWorld
uniforms and surface sampler on that class. These runs cover Sodium without
a shader pack. A multiplayer locator-bar visual check remains separate.

Both stock loaders also passed all six deep-water views on fresh copies of the
16,384-by-256 production ring. The original pool setup triggered 65 NeoForge
warnings when Minecraft tried to restore old block entities after the fixture
had replaced their blocks with water. The 26.4 fixture now materializes the
affected block entities before filling the pool. Both repeats finished without
those warnings.

### 26.4 Improved Fog

The Windows Vulkan check uses the copied production world at X=3072, Y=120,
Z=0.5 at dusk. The projection fixture now broadcasts its render-distance
change after login and waits for chunks at the camera and down the west-facing
view. With an eight-chunk login setting, the server previously kept sending
the shorter range after the fixture selected 16. An idle client mesher could
therefore satisfy the old capture gate before distant terrain arrived.
The corrected fixture passed tangent, handoff and radial-up views on Fabric
and NeoForge with Improved Fog both on and off, holding Improved Transparency
on. The test observer confirmed the applied fog setting and a loaded chunk
14 chunks west of the camera in each run.

A separate fixed-camera Fabric sweep used 16 chunks and Fancy clouds.
Switching Improved Fog off, on and off again preserved the ring and rim with
both Improved Transparency settings. A horizontal colour boundary on distant
water stayed at the same image row in all six captures. Both loaders also
completed the eight-chunk shallow-water check while toggling fog live,
including submersion, resource reload and resurfacing.

The water stripe in those captures came from interpolated terrain UVs. On its
single pixel row the Vulkan renderer interpolated the still-water coordinate
one representable float outside the sprite rectangle. Those fragments missed
the water colour and opacity adjustment. Both uniform publishers now expand
the valid still and flowing water bounds by one float step at each edge.

The repaired 26.4 stock clients repeated all three dusk views on Fabric and
NeoForge with Improved Fog on and off, Improved Transparency on and Fancy
clouds at 16 chunks. In the 854-by-480 tangent view, scan row 379 for blue
water whose immediate vertical neighbours agree within three blue-channel
levels and exceed the centre by more than ten on average. The four original
frames had 596-597 such pixels. All four repaired frames had zero.

The 26.4 world-generation fixture compares the single-column structure height
query with the generated chunk's density and aquifer output. Minecraft applies
carving and surface materials inside the same terrain-building call. Read the
chunk's noise-column heights before that call and convert their Y indices to
first-free world heights. At X=4096, Z=-120 on the production test seed, the
noise height was 94 and the finished chunk height was 82.

## Repeatable procedure

1. Copy a manifest for the new stable line. Set its `line`, exact Minecraft
   versions, matching Fabric and NeoForge cells, immutable official download
   URLs/checksums, dependency pins, isolated profiles/ports, and host tags.
   Leave status `pending`; do not copy old release evidence. Pin companion
   loader build dependencies too: Gradle configures both projects even when
   building only one loader. These are build inputs, not installed extra mods.
2. Include every patch between the first and last declared patch. Both loaders
   must have the same Minecraft versions. A new line gets its own manifest,
   not an untested wider range on an existing jar.
3. Validate and preview from a Java 25 checkout:

   ```sh
   python3 scripts/validate_minecraft_version_matrix.py config/minecraft-version-matrix-26.2.json
   python3 scripts/run_minecraft_qualification.py --tier quick --manifest config/minecraft-version-matrix-26.2.json --all --dry-run
   ```

   Dry-run is write-free and intentionally reports `INCOMPLETE` (exit 1).
4. From clean pushed source, run quick qualification by dropping `--dry-run`.
   The runner builds one frozen candidate per loader against the manifest's
   oldest ABI, verifies its identity/range, then tests that exact hash in every
   declared patch. The new line can require code adapters; qualification only
   detects incompatibilities, it does not fix them.
5. Run the existing nightly coordinator with that same manifest, the quick
   run ID, and an independently inventoried complete production world saved
   by the oldest target version or an earlier supported version:

   ```sh
   python3 scripts/run_minecraft_nightly_matrix.py --manifest config/minecraft-version-matrix-26.2.json --quick-run-id RUN_ID --production-world /absolute/path/below/dist/qualification --execute
   ```

   It derives the cell count from the manifest and runs the same ten fixtures
   per cell. No version-specific coordinator edits are needed. Optional
   read-only dependency, official wrapper ZIP, and hash-checked Loom seed
   caches accelerate both loader setups; they never substitute for runtime
   evidence. After a successful worldgen
   child only, the coordinator retains its verified source world at its
   original `run/nightly/02-worldgen-seam-structures/production/runtime/world`
   path for later copied-world forward-upgrade qualification; other disposable
   runtime state is removed.
6. Qualify copied-world upgrades, then complete release equivalence, packaging,
   staging, and explicit owner approval. Publishing is separate from testing.

Forward upgrades keep persisted RingWorld settings and every persisted-world
worldgen/structure fact strict. `RingWorldStrongholdTest`'s `biomeFamilies` and
`biomeIds` fields are deliberately different: they sample the **currently
running generator's** `BiomeSource`, not a saved-chunk biome-palette audit.
The normal same-stable-line reload comparator therefore still requires those
lists to match exactly. A cross-stable-line upgrade records an explicit
before/after/add/remove generator-sample comparison instead, while retaining
all other checks; it must not be described as an audit of persisted chunk
biomes.

Release equivalence and staging derive frozen-candidate metadata ranges,
quick-evidence cell counts, and public metadata version labels from the selected
manifest contract. The release descriptor's game-version list must match that
contract exactly; publication still requires separate owner authorization.

Optional client bundles and server overlays may be built for Phase 6 package
smokes from a format-1 qualified stage. Select the reviewed manifest and one
explicit loader runtime cell; this derives the exact Minecraft and selected
loader pins (and Fabric API only for Fabric) rather than reusing 26.1.2
defaults or requiring an opposite-loader dependency:

```sh
python3 scripts/prepare_release_packages.py --loader fabric \
  --stage-manifest dist/qualified-release/1.1.0+mc26.2/fabric/STAGING-MANIFEST.json \
  --qualification-manifest config/minecraft-version-matrix-26.2.json \
  --runtime-cell 26.2-fabric --fabric-api /absolute/path/fabric-api.jar \
  --output /absolute/path/package-review
```

The legacy format-2 `stage_modrinth_release.py` path remains separately
supported. A format-1 stage requires both new arguments and rejects a missing,
wrong-loader, stale-hash, or unpinned dependency input. Package creation is
still local and optional; it is not publication authorization.
The checked-in Prism templates are structural inputs only: format-1 assembly
rewrites their managed Minecraft and loader component versions in its temporary
copy from the validated runtime cell, so operators do not hand-edit JSON.

For the retained 26.1.x 55-PASS aggregate plus its explicitly selected repair
terminals, use `scripts/review_composite_nightly_evidence.py`. It rehashes the
selected aggregate/terminal/retained-artifact inputs and emits a read-only
coverage review which remains explicitly non-monolithic. It is release-audit
input, not replacement runtime evidence or publication authorization.

For a later targeted repair set, the same reviewer also accepts one or more
explicit `--repair-aggregate` inputs. Its generic mode requires the primary
aggregate's complete manifest cell×fixture key set; a repair may replace only
one of that primary's non-PASS keys, exactly once. It rechecks the selected
quick candidate/evidence hashes, each terminal's fixture class and aggregate
source provenance, and every retained PNG/log hash. Source-ABI terminals stay
source-ABI even when the retained candidate is unchanged. The output remains
non-monolithic release-audit input, never a new runtime PASS or publication
authorization.

## What is derived rather than hard-coded

`scripts/minecraft_support_contract.py` derives the oldest build ABI,
qualification version/label, bounded Minecraft and NeoForge metadata ranges,
same-file cell set, and evidence group from the selected manifest. Regression
tests exercise both 26.2 and a synthetic future stable line without changing
runner code. Historical 26.1.x defaults remain only for legacy API callers and
old evidence; operator paths pass the selected manifest contract explicitly.

The scripts do not yet guarantee support for a different Java generation,
loader versioning scheme, or changed Minecraft ABI. Those are explicit porting
changes, not reasons to duplicate the entire test pipeline. Release-equivalence
and staging support are implemented and static-tested; a 26.2 publication still
requires its real clean frozen-candidate evidence, staging execution, and owner
approval.

For external dedicated-runtime inputs only, a worker may set
`RINGWORLD_QUALIFICATION_DOWNLOAD_CACHE` to an existing absolute, read-only,
non-symlink directory outside the checkout, home, and qualification tree. Its
read-only regular entries are `<algorithm>/<digest>` (`sha1` or `sha256` with
lowercase exact-length hex), using the manifest's exact checksum. Each
entry is copied into the disposable cell and rehashed before use; a missing
entry falls back to the pinned no-redirect HTTPS fetch, while a bad path,
symlink, oversize entry, or hash mismatch fails closed. This cache is an
optional verified byte seed, never a download bypass or runtime-evidence
substitute.

Every external dedicated fixture independently downloads and rehashes its
pinned Mojang server input before invoking the reviewed official installer.
It seeds that verified input at the installer-owned `server.jar` location for
both loaders, avoiding only the installers' duplicate Minecraft transfer;
Fabric's reviewed argv consequently omits `-downloadMinecraft`. The installed
Fabric launcher binds that verified root file directly; NeoForge must still
create a separate hash-bound server copy before any runtime can pass.

For quick and nightly Gradle preparation, `--gradle-loom-cache` may likewise
name an external read-only Mojang seed. It is revalidated from the version
manifest, version JSON, and asset-index SHA-1/size records before each copy
into an isolated Gradle home. Fabric receives the validated manifest, version
JSON, client/server jars, and indexed assets below `fabric-loom`; NeoForge
receives those same four Mojang files under its `neoformruntime/artifacts`
names as well as indexed assets under `neoformruntime/assets`. It never enables
Gradle offline mode: missing cache entries continue through ordinary pinned
network resolution.

The external-runtime download cache and Gradle Loom seed are independent
optional accelerators. The former currently holds 13 exact runtime download
entries; neither cache changes candidate identity, retries, or PASS criteria.

Local staging inputs for the planned 1.1 release are separate:
`deploy/qualified/26.1.x-release.json` / `26.1.x-changelog.md` and
`deploy/qualified/26.2-release.json` / `26.2-changelog.md`. Their existence is
not a support or release claim. Stage each with its own manifest, quick run
and byte-equivalent public candidates only after its remaining release gates
pass. The 26.2 notes explicitly distinguish the qualified OpenGL path from
unqualified experimental Vulkan and explain that rollback requires a matching
pre-upgrade world backup. Nothing in this preparation uploads or publishes.

After a qualified quick run, `scripts/stage_qualified_release.py --from-frozen`
may materialize local public candidates without rebuilding Java. It copies every
non-metadata archive member byte-for-byte and changes only the equivalence
allowlisted loader descriptor ranges/version and `ringworld-build.properties`,
then verifies equivalence again. This mode has no `--fabric-jar` or
`--neoforge-jar` inputs. Its public corresponding-source URL is the hash-bound
frozen-build commit from strict quick evidence (which must be in pushed public
history), while the current clean staging checkout is recorded separately as
operator provenance. It neither reruns nor claims runtime qualification.

New staging invocations require explicit `--manifest`, `--config` and
`--changelog`; the previous implicit 1.1 inputs are removed. See the current
[six-JAR export sequence](JAR_EXPORT.md). Quick evidence qualifies staging,
but full release/nightly review and owner visual checks remain separate gates.

For 1.3 onward, public NeoForge metadata uses
`SupportContract.neoforge_release_range`: `[minimum,)`, derived from the
oldest pinned NeoForge version. Minecraft bounds remain unchanged. Frozen
candidates retain their exact tested loader bounds and manifest dependency pins;
the public metadata transform removes only the loader upper cap. Staging and
package validation reject an accidental reintroduced cap or a lowered minimum.
This permits subsequent loader updates without claiming they passed the retained
tests. Test current loaders before publishing, and retain their exact evidence.
Historical published jars and qualification records are not rewritten.

Version-owned source APIs live under `src/versions/<oldest-ABI>/main/java` and
`client/java`. Both loader builds use the same selected directories:
`gradle/version-sources.gradle` selects the newest checked-in ABI not newer
than the requested stable game version. Shared sources remain in `src/main`
and `src/client`; narrow density-context, surface-signature, GUI, and GPU
adapters hold unavoidable differences. A future release tries that existing
ABI and must pass compilation/runtime checks; selection is not support proof.

The 26.2 rendering/GUI changes were checked against the
[Fabric port notes](https://fabricmc.net/2026/06/15/262.html) and
[NeoForge migration primer](https://docs.neoforged.net/primer/docs/26.2/),
then confirmed against the pinned game bytecode. Decompiled reference material
stays ignored under `dist/`; it is not contributed or distributed source.

## 26.2 checkpoint — 2026-08-27

- Official Minecraft 26.2 client/server, Fabric Loader 0.19.3, Loom 1.17.20,
  Fabric API 0.158.0+26.2, NeoForge 26.2.0.69, and ModDevGradle 2.0.144 pinned.
- Manifest-derived candidate grouping and focused regression tests implemented.
- Both 26.2 loaders compile and package, with all 338 unit/parameterized cases
  passing per loader. The existing 26.1.2 dual-loader builds also still pass
  all 338 cases after selecting the older source ABI. These are exploratory
  source-build results, not clean frozen-candidate runtime evidence.
- Version adapters cover the changed density/surface, registry fixture, GUI,
  render submission, neighbor-readiness, and GPU APIs. Cached exploratory
  Fabric 26.2 creation UI passes all thirteen captures after fixing duplicate
  inherited `DynamicTransforms` binding; its Atlas UI passes all eleven
  captures plus the ordered live-revision and session-clear probe. These do
  not prove world rendering or frozen-candidate compatibility. Matching cached
  exploratory NeoForge creation and Atlas UI checks also pass all thirteen and
  eleven captures respectively, including revision, normal-disconnect, and
  session-clear checks; the full nightly/release gates remain pending. Removed
  density classes and relocated surface suppliers are kept in version-owned
  mixins; a capitalization-only region method rename uses shared alternative
  selectors and retains its required alias redirect.
- Existing 26.1.x evidence is retained; no new publication or live-world change.
- Historical pre-depth quick run `20260827T054844Z-eab4ee8cebfb` on pushed
  `8048871` passed both dedicated-server cells with independently verified
  frozen hashes, but predates the rendering correction. Current attempts
  `083411Z` (cancelled before games) and `085115Z` (Mojang POM failure) do not
  qualify the line; `090236Z` on `7fae756` passed both frozen 338-test builds but
  failed Fabric's diagnostic build on Maven POM connection errors before either
  dedicated runtime launched. The full nightly matrix and copied-world upgrades
  remain pending. No publication is authorized by these partial results.
- Current corrected quick `20260827T094338Z-ceae3f67c0d7` on pushed `078b96d`
  passes both loaders after verified cache/server-seed improvements. Subsequent
  nightly `20260827T100055Z-c2686d8aeaa8` passes four Fabric checks but reveals
  a boat fixture metadata assumption. Common fix `cbd0814` checks the created
  instance; refresh frozen candidates and target multiplayer before continuing.
  The stopped aggregate is 4 PASS / 2 FAIL / 14 INCOMPLETE, including one
  deliberately cancelled NeoForge preparation. Existing local 26.2 packages
  predate the fix and must be restaged; no historical evidence is relabelled.
  Quick success alone does not authorize support metadata or publication.


Qualification clients now run hidden and muted in disposable profiles by default.
For a production copy whose default C/4 camera is obstructed, the nightly
coordinator and production-render operator accept `--projection-camera-x X`.
It changes only the canonical X pose, records that choice, and preserves all
settling, image, geometry and frame checks. The September 20 copied wall-study
world uses X=3072. An explicitly requested visible Gradle qualification run can
set `-PringQualificationBackgroundClient=false`. These fixture changes do not
modify the retained frozen mod jar or its recorded candidate-source identity.

See [release-test setup and capture consolidation](RELEASE_TEST_SPEED.md) for
verified cache inputs and one-session four-environment projection coverage.

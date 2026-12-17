# Minecraft 1.20.1 beta source checkpoint

The active 26.x reference for 1.5.0-beta.1 is `815eed302feeb215adb0ea7913bd57fe6be9d3b7` with the 1.21.1 Atlas changes at `1d7b23a3e29a051b8edf1336411bf7073ae59ac0`. The build files select Fabric Loader 0.16.14 and Fabric API 0.92.12+1.20.1, and Forge 47.4.28. The same Forge-family JAR requires independent testing on NeoForge 47.1.106.

## Reconciliation with merged PR 329

The merge at `815eed302feeb215adb0ea7913bd57fe6be9d3b7` has the same Git tree as its reviewed second parent, `f41e66da7c833b45fe4686b83cc6ff24664799dd`. Relative to the original reference `9abac63d124b1941bab1117cdc6d0030cd526b5c`, six paths changed. The 1.20.1 queue and its five tests have the same Git blobs as the merge (`836e6b2d2dfab9ebb7825b2dc01439ac76951471` and `97314f261757e572e75b009b778a137a089f31da`). The pregeneration-service change has the same stable patch ID on both branches, `cc94ec4b087a1ee18e58b17dcb8a9003fc094d5f`. Local checkpoint `0b40159` already contains all three changes. The other paths document and test retention of a failed 26.x lifecycle world. The 1.20.1 fixture retains its first-stop files and stopped save in its isolated run directory. [Merged PR 329](https://github.com/Delaser/RingWorld/pull/329)

The six retained evidence files in the exact-recapture section still match their recorded SHA-256 values. The Java 17 6,144-edit witness, five queue cases, enclosing 94-case Atlas run and 515-source compiler result continue to apply. The merge leaves the Atlas sampling, mesh, shader, DH and cache-format inputs unchanged. The earlier vectors, logs and frozen JAR retain their original reference and artifact hashes.

Main Build reported that all 11 PR checks passed. Both Minecraft 26.1.1 NeoForge trials ended with 4,194,304 of 4,194,304 cells on disk. One reopened with every cell present. The other reopened one cell short and recovered it by final shutdown. The trials did not instrument the cause. On 1.20.1, a missing cell at either stop or at server reopen fails the fixture regardless of later recovery. Native results for Fabric, Forge and NeoForge remain pending while Main Build qualifies the replacement JARs.

## Standalone Java 17 checks

Run from the root of this worktree using Temurin 17.0.20.1+1. Both commands limit Java to one active processor and 256 MiB of heap. The runner creates a fresh directory for each invocation and returns the compiler or test exit code. The required artifact paths and SHA-256 digests are in `diagnostics/inputs.json`. The Mojang inputs are the [1.20.1 release manifest](https://piston-meta.mojang.com/v1/packages/b5489b3b37d583dd6d6e6c4b8db4e02784b01efb/1.20.1.json) client, client mappings and library artifacts. Point `--cache` at an existing Gradle modules-2/files-2.1 directory if it is outside the default location.

```powershell
$jdk17 = 'C:/Users/Admin/.codex/worktrees/2769/RingWorld/.codex-tmp/jdk17/jdk-17.0.20.1+1'
python versions/mc1.20.1/diagnostics/check.py atlas --inputs .codex-tmp/mc1201-abi --jdk $jdk17
python versions/mc1.20.1/diagnostics/check.py shared --inputs .codex-tmp/mc1201-abi --jdk $jdk17
```

### Atlas, cache, mesh and wire

All 94 cases in the ten selected JUnit suites passed. All 13 containers completed. Java compiles the project and tests against named class declarations. AutoRenamingTool maps only the project and test classes back to the production namespace. JUnit runs them against the original Mojang client JAR without launching the game. The run took 2.633 seconds and its cache reuse probe recorded 121,600 bytes across 200 writes.

The retained console output is `.codex-tmp/mc1201-abi/atlas-612ff2bh/junit.log` with SHA-256 `d897fb81e1657872986198af1c0751f48cab4b2817c307af870e1a35ee85b794`.

### Common and client compiler

At local commit `8311ca1c4feb3c9ff225f655cfca9ce81dc92e99`, a compile of 334 source files under `src/main/java` and `src/client/java` returned exit code 1. There are ten diagnostics in production files and 76 in acceptance fixture files. Production diagnostics concern structure frequency/exclusion rules (six), asynchronous chunk writes (two), and interaction reach (two). The file classification is reproducible in the script. Its output directory contains the full javac argument file and diagnostic log. The retained compiler log is `.codex-tmp/mc1201-abi/shared-p632zp2z/javac.log` with SHA-256 `63e2563ca2ede8e10b83c28ecd5a29b021ec6ff8ef94b15a4a1389c50c9ac699`.

The compiler uses `--release 17 -proc:none`. Loader sources, Gradle resource processing, Mixin application, graphics, the DH runtime, and packaged JARs need separate checks. All three native loader runs are pending.

### Shared compiler follow-up

The same independent compiler invocation now exits 0 for 337 common and client sources, with zero production-file and zero fixture-file diagnostics. The retained log is `.codex-tmp/mc1201-abi/shared-ooq4c3lh/javac.log` with SHA-256 `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66`. Javac reports deprecated and unchecked API use. This count excludes all platform-owned sources and Mixin transformation.

The implementation now observes the actual IOWorker completion future, tests monument frequency and exclusion against the 1.20.1 predicates, and retains the native portal ticket and rectangle lookup. Reach adapters preserve the platform's distance comparison and range attributes. Forge 47.4.28 routes some checks through canReachRaw while NeoForge 47.1.106 calls canReach directly. These differences were checked against both official source artifacts. The NeoForge sources JAR SHA-1 is `af619bda431767a086f2da56147d562deb190dfa`. The same-JAR loader check remains pending.

### Loader declarations, saved sections and optional terrain shaders

The worker-side native cache copy and incremental mip-row upload follow 1.21.1 checkpoint `5dc2ff569801634b078fae79c896001fbcfd2f8b`. The 1.20.1 renderer retains its own mesh format, shader registration, pose and fog interfaces. The industrial wall uses cracked deepslate bricks in the accent band where 26.x uses tuff bricks.

The shared compiler covers 355 files with zero production and zero fixture diagnostics. The additional `test-compile` scope includes every Java source under `src/test/java` and passes all 501 sources. The original ten Atlas suites passed all 94 cases after the cache changes. The separate `sections` suite passed all three tests against the unmodified Mojang 1.20.1 JAR. A constructed full-chunk NBT sample exercises signed section Y, a packed block-state palette, a biome holder and a non-straddling surface heightmap. Invalid, foreign and older samples are rejected. Reading a real saved world through the game remains a runtime gate.

The `shaders` scope passed six tests. It exercises both terrain shaders from Sodium 0.5.12-beta.2 and Embeddium 0.3.31, plus the generated fallback and transformed-pack vertex decoders from Iris 1.7.6 and Oculus 1.8.0. These tests read the selected releases directly. They exercise source rewriting and idempotence without creating a graphics context. The exact optional inputs and URLs are in `diagnostics/inputs.json`.

```powershell
python versions/mc1.20.1/diagnostics/check.py sections --inputs .codex-tmp/mc1201-abi --jdk $jdk17
python versions/mc1.20.1/diagnostics/check.py shaders --inputs .codex-tmp/mc1201-abi --jdk $jdk17
python versions/mc1.20.1/diagnostics/check.py test-compile --inputs .codex-tmp/mc1201-abi --jdk $jdk17
python versions/mc1.20.1/diagnostics/loaders.py --shared .codex-tmp/mc1201-abi/shared-epb21fzz --jdk $jdk17
```

For the loader command, pass the directory from a successful `shared` invocation and place the files listed in `diagnostics/loader-inputs.json` in the input directory's `loaders` subdirectory. Sources are the official Fabric Maven, Forge Maven and NeoForged releases. The checker extracts the selected five Fabric API modules from the Fabric API bundle and translates only the referenced Minecraft class names in their declarations using the official and intermediary mappings. Forge and NeoForge use their own universal/FML/eventbus libraries. Each loader compiles in a fresh directory with `--release 17 -proc:none`. Fabric compiled 12 platform sources. Forge 47.4.28 and NeoForge 47.1.106 each compiled the same eight Forge-family platform sources and emitted nine byte-identical class files. The check excludes Mixin annotation processing, game transformations, packaging, and loader startup.

| Local evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `atlas-t1t8gst6/junit.log` | `e908ccd123737d62b2cc017abcd1c03fd9b8715b17ed5c3aa8d50a29edcb01f9` |
| `sections-9q2ogwsz/junit.log` | `efcf05f351ef832bfaf4501a34c001916967c1e456c0fdc105e90d0ba3849873` |
| `shaders-icwapylp/junit.log` | `30b0e8e478b7c14b2ac9633edc2f0daf1f28e881c6461fe89f5027dc23fb50c3` |
| `shared-epb21fzz/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |
| `test-compile-uqix7dpl/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |
| `platforms-p7iej2hr/forge-family.json` | `2809e811e8d34398d55757a6130112669e33a69a66b233b82b63bdc944ef7d98` |

### Terrain visibility, cache identities and Distant Horizons

The pinned Sodium and Embeddium implementations replace 1.20.1's terrain graph and layer draw. The client now selects their section/face culling adapter and curves each canonical visibility bound against the renderer's own frustum planes. Both loaders route block-entity transforms through the same RingWorld pose calculation. The native cloud renderer remains selected through the two mods' cloud Mixin option. Vanilla worlds keep vanilla cloud geometry. A first-build coverage snapshot follows each generated terrain draw list, including separate Iris shadow lists. An empty list or a visible unbuilt non-air section in the near region keeps the opaque Atlas floor. The native chunk identity, two-tick and adjacent-fringe checks remain active. Only a client render run can establish visual and frame-pacing behavior.

The Java 17 `test-compile` run passes all 515 source files with Iris/Sodium on its classpath. The new `shared-forge` scope separately compiles the 368 shared files using Oculus/Embeddium. Both report zero production and fixture diagnostics. The `shaders` scope now passes nine cases including near-region readiness, finite rims and a camera moving with a retained renderer list.

The `cache` scope passes 62 cases covering the fixed fingerprint vector, per-cell changes, disk and wire round trips, cache image equality, asynchronous writer behavior, settings migration and protocol identity. The `dh` scope passes six cases using DH 3.3.3's published API implementation on the classpath. They exercise synthesized DH columns at steps 1/2/4/8/16 over both half-chunk rims, sparse-column retries, highest non-air span, native water tags, light and negative surface Y. The packed span's top Y includes the height of the last block and agrees with the native Atlas height convention. These tests use block wrapper stand-ins and vanilla's water tag from the official client. DH data generation, event cancellation, renderer selection and on-screen appearance still need game runs.

Place `DistantHorizons-3.3.3-1.20.1-fabric-forge.jar` (Modrinth version `6UnEfsRQ`, SHA-256 `a537a71171d935540b56b7598d0de2c106f6f5026336c713d89a1d9ea0ea14e3`) in the inputs directory for `dh`. Run each named scope with the same `check.py` command as above. Independently, `javap -s -public` output is identical for all 14 API classes referenced by the compiled DH adapter against API 7.2.0 and this 1.20.1 mod. The sorted class list with member descriptors is 20,189 bytes with normalized LF and SHA-256 `e1414ec5fdc03310dba76bcfb162950d0a5f84f4b54ebeaf394a110dc97ca193`.

| Evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `cache-jvnkx4g5/junit.log` | `844d4c4a7dd61ba254f81c09e79568fc0bd6d90b49be84b55cb22ff10666c88c` |
| `dh-i_w3a5xa/junit.log` | `dfd7ba62858af9ace9a57d9dfb560b92d7d66ec81877ea8323158a1e29924f3d` |
| `shaders-xi0nmu93/junit.log` | `f837599eded922ff61047fbb5ee12b126307019051426999d69dbd867a53f3ca` |
| `test-compile-djkwsqmk/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |
| `shared-forge-agm2x_d7/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |

### Transport, metadata and local acceptance

Twenty-seven loader contract tests passed independently on the Fabric, Forge and NeoForge compiler outputs. The tests inspect registration, direction and thread dispatch, the shared settings/preview protocol, shader and UI contracts, chunk-future admission and active loader metadata. The target classes used for four bytecode inspections came from the official 1.20.1 JAR and mappings. The retained per-loader JUnit logs are in `.codex-tmp/mc1201-abi/transport-_zovrfte`. The headless-admission test now inspects the active Forge-family bootstrap in the normal loader test graph.

Both modules expand the embedded beta identity and expose `runOptionalVisualSmokeClient`. Each invocation gets its own module-local game directory. Supply `-PringSmokeId=<name>` to retain an identifiable run. Preparation checks for existing saves, config, logs and caches. The verifier requires eight nonuniform screenshots, the partial and complete shader-draw markers, wall faces, authored lighting on/off, sky changes, a single reopened save, and both disconnect cleanups. These tasks have been checked as source. Running Gradle and the clients still requires the coordinated slot.

### Mixin processor and Forge-family reach

Forge's 0.8.5 processor rejected the former three interface injectors. The replacement is a concrete Player Mixin on the interface already implemented by the Forge-patched Player. Ordinary block/point checks delegate directly to the respective Forge defaults with the nearest target image. Both pinned releases compute entity reach from the inflated target AABB and the squared final distance. The server Overworld adapter keeps their strict comparison and selects the nearest box. Two argument hooks handle Forge 47.4.28's additional raw block lookup in use/dig packets. NeoForge 47.1.106 only calls the ordinary block path. The current platform check compiled 12 Fabric sources and ten sources per Forge-family loader and compared 11 byte-identical Forge-family class files.

Java 17 `javac -proc:only` ran the published Mixin Targets and Injection processors against the checked 1.20.1 declarations. Fabric used its 0.15.5+mixin.0.8.7 processor and intermediary names, and Forge used the published 0.8.5 processor and MCPConfig SRG member names. Both ran with one processor core and 256 MiB heap. The standalone Fabric check processed 114 Mixin classes with ten warnings. The Forge check processed 116 with one warning. Each exited 0 and wrote a nonempty refmap. The warnings include the alternate patched-only entity insertion method and string targets for nested classes. Both Forge-family source JARs confirm the insertion helper. Native Loom/legacy Forge resource remapping, Mixin application, packaged artifact checks and game runs remain separate gates.

Each output directory contains `javac.args`, `target.srg`, `output.srg`, `processor.log` and `refmap.json`. Replay the retained invocation from this worktree using `$jdk17/bin/javac -J-Xmx256m -J-XX:ActiveProcessorCount=1` and a single javac argument consisting of the at sign followed by the path to the saved argument file. The mapping input binds the official 1.20.1 class/method descriptors to the published intermediary or SRG names. Forge processor JAR SHA-1 is `06d1c8bf4c28e697f472a83bd6add76ec4951734`.

| Evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `ap-fabric-6fr9mz97/refmap.json` | `12cb48da68fcdeb823733cb3440d29557eb1443e0425980653cc8d8ff588282e` |
| `ap-forge-1uc4lnio/refmap.json` | `61dd84efa5d883bf3fe1105af44e25d8fac62709fdd3c5d1edc05bd1ac0b9572` |
| `platforms-5698mpz9/forge-family.json` | `66261b0d1934c0b1f7b41382ef736d47282ba6100d703203d2b5761423b01661` |

### Offline GLSL linking

All eight core shader programs linked with Khronos glslangValidator 11.13.0 (Windows executable SHA-256 `64df5da3b9b496b764fe7884fb730814639bf4b200da6fc4ed5fb1d6fc506302`). Reflection matched the program JSON uniforms, samplers and shader-declared vertex attributes. The same compiler linked twelve patched terrain pairs from the pinned Sodium and Embeddium JARs with their own includes. Both exercised compact vertices with fog and fragment discard independently enabled or disabled. Embeddium also exercised its ordinary vertex format. Each retained active layout and handoff uniforms.

Run the `shaders` scope first, then pass its output directory to the link check. The retained input was `shaders-jp1y2i1x` (9/9 cases) and `glsl-u8vhd9y3` holds the 20 link and reflection logs. Third-party shader sources stay in the local evidence directory. In-game shader packs, GL drivers, and render ordering still require client runs.

```powershell
python versions/mc1.20.1/diagnostics/glsl.py --compiler .codex-tmp/mc1201-abi/glsl/glslangValidator.exe --shaders .codex-tmp/mc1201-abi/shaders-jp1y2i1x
```

### Native watch-window and Medium mesh vectors

The Java 17 `topology` scope passed 25/25, including comparisons with Minecraft 1.20.1's own chunk-range predicate. The checks cover periodic image folding, duplicate suppression on a circumference smaller than the view, travel across the seam and the rim, shrink/expand, and long teleport removal/addition. The tracking fixtures initialize vanilla registries before first loading ChunkMap. The scope also includes map/compass coordinate behavior, portal bounds and chunk write tracking. Evidence is `topology-gl4o_ck5/junit.log` (SHA-256 `2aad69a03667aebcaf4fbeb980dabf9d7f5dd48920e203169e3c62fafa070ddb`).

The first `mesh` run preserved the legacy 1.4 expectations and passed 71/79. All eight differences were at Medium resolution. Mainline commit `725a7a049e9f4be31678f7547de240d85e2e0d43` moves the reconstructed point to the centre of the captured block, 1.5 blocks into each two-block cell. Compared with 1.4, this changes 512/512 dense sampling rows, 483/512 sparse rows and six mesh digests. Steps 1, 4 and 8 retain their original reference values.

An independent probe read the local frozen 26.3 reference JAR (SHA-256 `83847a8ff3a5f696e89a1e06b3c02d65e4d610b11f20c4e030770afc67875284`) from run `20261201T122048Z-38f21196b168`. The Atlas, mesh, geometry, LOD quality and render-profile sources in its sibling sources JAR match commit `9abac63d124b1941bab1117cdc6d0030cd526b5c`. Running the same probe against this JAR on Java 25 and the backported classes on Java 17 returned identical results for 4,096 sampling rows and all 32 physical XYZ/UV/material stream digests and vertex counts. The probe under `medium-oracle-qjdkwze_` retains both runs. The LF result SHA-256s are `860d3a36cfaea25a4391f557221a47fece9b73582db3cccac43996773987a787` for sampling and `8eeb1c2c1cb7333fa2dab94c735baeafd49bc17126b9312e9cc78edc33bd40fa` for the mesh comparison.

The step-2 tables and updated test readers come from 1.21.1 commit `23495c50fe4fe4b6bb83b55e26983786ef4eb553`. Its `src/test/fixtures/medium-reference` directory records their generation and independent reconstruction of the extra intrinsic coordinates used by the backport. The 1.20.1 suite validates those coordinates in the complete ordered stream, including all six changed variants. The new tables' SHA-256s are `b8f253081df1cb390b136541baea998fe5010de58863dbd066174e6a3af8e452` (sampling) and `68b454f546602b71b4843fca879bf7f7857ac8ad1df52d3f2296da1eb27b480f` (mesh). The old tables remain available. Running `check.py mesh` now passes 79/79 on Java 17. The original `mesh-m9iiiq_x/junit.log` SHA-256 is `1a6cb27e86db7515d8f532fbc969b99cbb1583c9635e0884d454ba4b219ec623`. The passing `mesh-_kbv3tig/junit.log` SHA-256 is `f070faafae5ad37dde99ec190b8f52dd1a3e4eeb8b997c5cbffe2c1cb643a5b3`.

### Exact recapture through shutdown

The Java 17 integration uses the shared queue, five regressions and three service call-site adaptations from 1.21.1 commit `60b59db47f77104490b9cd1f924706c855ca3796`. At local checkpoint `0b4015976d954776bc2f967a1384eacb9a85588f`, the 26.x feature reference was `9abac63d124b1941bab1117cdc6d0030cd526b5c`. [PR 329](https://github.com/Delaser/RingWorld/pull/329) is the source of the targeted repair.

On a row of 8,192 columns, enqueue edits for columns 0 through 6,143 at row 2. Drain at most 64 per call. The original 1.20.1 queue emitted 36,864 entries. The fixed queue emitted exactly the 6,144 requested cells once each. Full capture of the first 16 cells at row 1 now clears both queued and deferred work there, preserves (31, 0) as pending and (16, 1) as deferred. A deferred cell edited and successfully recaptured before stop produces zero further shutdown work. The native server still obtains loaded chunks with getChunkNow and invalidates genuinely unavailable dirty cells at stop. Colour-only updates do not acknowledge full capture.

Run `check.py recapture` with the Java 17 paths above for the five queue cases. The full `atlas` scope also passes 94/94, including those five. The `test-compile` run reports 515 sources with zero production and fixture compiler diagnostics.

The opt-in native visual fixture retains the authoritative settings and Atlas files under `ringworld-first-stop` after the server has stopped and before same-process reopen. At final shutdown the verifier independently parses both this pair and the reopened world's `data/ringworld` pair. Each must match its immutable settings and contain all 262,144 cells of the 2048 by 128 Atlas. The verifier also requires the reopened server to report loading all 262,144 cells from disk before the client becomes ready. It checks world identity and revision across the two stops. Both pairs remain under the isolated run directory if verification fails. Set `-PringPython=<executable>` for a Python 3 interpreter other than `python`. The same manual check for an isolated packaged run is:

```powershell
python scripts/verify_backport_atlas_v11.py <stopped-directory>/settings.dat <stopped-directory>/terrain-atlas.rwat.gz --content-identity
```

The independent format-11 parser uses the packed-layer logic from 1.21.1 checkpoint `cb4ce85535192da2d4998057aa74f15c4d4be36a`. All nine Python disk-verifier tests pass. A separate Java 17 codec probe used Minecraft 1.20.1's SavedData writer and the actual RingTerrainAtlas writer to generate a 262,144-cell synthetic pair with both packed layer bytes set. The verifier counted every cell and derived the same saved-world identity as the writer. These are unit and codec checks. The real first-stop/reopen/final-stop gate for Fabric, Forge and NeoForge awaits the serial slot.

| Evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `recapture-legacy-yzd4nwai/result.log` | `8454c3dac964e56563106d06413f2adc1c77e0cbafe94bfce828c4e258636aeb` |
| `recapture-fixed-3cs5slia/result.log` | `c64d6208abcadf99bf3203cc382d83d14461a29e4b37f10fd87ac58eae6b7276` |
| `recapture-ohxfu1kd/junit.log` | `51c04784facda35eae5ecffc64e33e1798f5ad59cba6f67c844cc55319d8308f` |
| `atlas-h_h6gjxd/junit.log` | `df25e467494f3e4005df928c24d194e51a215b8ff1c04d6e559bdb243fedb3e7` |
| `test-compile-n5obaxm6/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |
| `native-disk-codec-gr3wrnqq/layered-report.json` | `282d008d4afb2da32b213b437949ce54686cba1846e52a49cbabdadda3b3f793` |

### Periodic chunk-presence queries and finite rim rows

On the original 1.20.1 source at `74f3dd4`, ten chunk-presence cases failed and all four shader source-contract cases passed. The old test oracle treated each chunk as owning a full square of Atlas samples. For a 144-block band, physical Z ranges from -72 through +71 and the outer chunks each intersect only eight blocks. The revised oracle counts missing samples by the physical chunk containing each sample centre. It checks row boundaries, complete chunk counts and the first missing chunk for steps 1, 2, 4, 8 and 16. At step 16 the first sample is centred on block -64, so chunk Z=-5 owns zero samples and is complete even in an empty Atlas. Chunk Z=4 owns the final sample at +64.

With that independent oracle and the original production code, five cases still failed at the periodic query for chunk X=-1. Restoring `Math.floorMod` in `isChunkPresent` maps both seam images onto the canonical count while preserving the rejection of out-of-range Z rows. The focused Java 17 suite now passes 19/19, including checkpoint repair, snapshot, wire, disk and clear. The existing shader assertions already matched the 1.20.1 fragment program. The tests now also pin the opaque water backing and the side/replacement guard for vertex colour. Shader code was unchanged.

Replay with `check.py presence` using the Java 17 command above. Each retained JUnit log is under `.codex-tmp/mc1201-abi`.

| Run | Result | JUnit log SHA-256 |
| --- | --- | --- |
| `presence-4wlr89p0` | 4/14, original source and tests | `7e5abd62f93bddd1dc37ac99374ffa7724391614719a0fd6a3c01cbaeaaa1ae1` |
| `presence-5r0lc2gf` | 14/19, corrected oracle only | `1e1e20fea9567ab0e589c42e5fe4beee0340508d29f0da0f79d0f8a5cc87ed61` |
| `presence-e_67ils6` | 19/19, fixed query and both shader guards | `278ede585ff17fb8d3bd7d1360784b9d27c2321e8065b28e928fa5c6f4664552` |

### 1.20.1 model offset selector

The two redirects share a group that requires exactly one offset call. On Fabric the native ten-argument `ModelBlockRenderer.tesselateBlock` owns the call. Forge 47.4.28 and NeoForge 47.1.106 each delegate from that method to the Forge-named overload with `ModelData` and `RenderType`. Their `ForgeModelBlockRenderer` subclasses inherit this overload. The same Forge refmap was checked against both installer outputs.

| 1.20.1 target | Native offset bytecode position | Extended offset bytecode position | Chunk write in Level.setBlock |
| --- | --- | --- | --- |
| Fabric, intermediary names | 33 | No extended method | 55 |
| Forge 47.4.28, SRG names | No call | 39 | 124 |
| NeoForge 47.1.106, SRG names | No call | 39 | 124 |

The classfile check used the pinned Mojang client and Fabric intermediary mapping. For the Forge-family targets, ForgeAutoRenamingTool 0.1.22 recreated the installer input classes using the joined SRG mapping and installer fixes. The four source checksums for `ModelBlockRenderer`, `Level`, `LevelChunk` and `LightEngine` matched both installers before their client binary patches were applied. The Fabric and Forge Mixin processors completed with zero errors for 114 and 116 mixins respectively. The standalone processors use vanilla signatures and warn about the extension being absent. The two patched binaries establish the extension descriptor and mapped offset member. In-game Mixin application still requires a launch on each loader.

The native selector covers the ordinary model renderer. Indigo's forced/custom model path, Sodium and Embeddium own separate offset calls. The pointed-dripstone shape hook handles the shape independently. Dripstone model alignment through those optional rendering paths needs separate runtime coverage.

### 1.20.1 surface light recapture

The level hook forwards the new state and the previous state returned by the one native chunk write. A null result skips the Atlas callback. Each invocation retains its own states across nested placements. In all three inspected methods the non-null branch returns success. The existing surface/support eligibility and side/layer handling still apply. For eligible surface edits the native `LightEngine.hasDifferentLightProperties` chooses between the edited cell and the 15-block neighborhood. The Forge-family implementation also consults position-sensitive emission.

The Java 17 `light` diagnostic passed all 14 cases with the Mojang client classes. It checks the entire set queued from an interior row at X=0. Stone to dirt schedules exactly one present cell. Torch to air, air to torch, glass to stone and stone to glass each schedule the expected 961 distinct cells across the seam. A separate Java harness invoked the actual compiled level handler against controlled collaborators. An outer stone-to-dirt write triggered both a nested torch-to-air write and a failed nested write. A fourth, client-side write also returned its previous state. Each write ran once and only the two successful server mutations reached the observer, with their original positions and old/new state identities. All 516 shared production, fixture and test sources compiled with zero errors.

Run `versions/mc1.20.1/diagnostics/check.py light` or `test-compile` with the Java 17 and verified input arguments above. The native first-stop, reopen and final-stop disk checks still require the exclusive host. The 1.21.1 first-stop deficit has no established cause on 1.20.1.

| Local evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `loader-bytecode-8bt6hh3a/selector-report.txt` | `90e26d671c9626e16945c2eb18f86977809a4c6aa1d4a793bc3adb341d98864a` |
| `ap-fabric-dcpkuoew/refmap.json` | `0271c1ac4a70d661104550a08599dcf1549e5b9dcca18971ea5ca62c6b9675f0` |
| `ap-forge-l18ev_dj/refmap.json` | `86e3b462680aac7a3373370c55c3f8ee09785345d3022d05ed439e7279fc9346` |
| `light-yi2k70cg/junit.log` | `33963b47d48285922af4c2af71d681a3f5db2a8cf53f02dbe1280d406840e76f` |
| `nested-edits-ociecoom/result.log` | `443e52d41c2f30af5dc99fe37c4eecfeebc11364108817bf4ba6fc7433b5c404` |
| `test-compile-xfi1ul9_/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |

### Optional mesher dripstone offsets

The 1.21.1 change at `66bf8caa5c7db651c973322708f157dc7cbfe85e` identifies the separate Sodium offset site. In the 1.20.1 binaries, both meshers pass a context and build buffers to `renderModel`. The current state is the receiver of the offset call. The redirect preserves that receiver, the renderer's world view, its existing offset-function guard and its returned vector. The shared position helper changes only noncanonical X for pointed dripstone in the active ring Overworld. Indigo's two independent calls use the same position helper.

| Pinned renderer | Method | Offset invocation | World input |
| --- | --- | --- | --- |
| Sodium 0.5.12-beta.2 | `BlockRenderer.renderModel` | `method_26226` at 74 | `context.world()` |
| Embeddium 0.3.31 | `BlockRenderer.renderModel` | `m_60824_` at 90 | `context.localSlice()` |
| Indigo in Fabric API 0.92.12 | `TerrainRenderContext.tessellateBlock` | `method_26226` at 9 | Terrain context's block view |
| Same Indigo module | `BlockRenderContext.render` | `method_26226` at 4 | The supplied block view |

The two Mixin processors completed with zero errors for 116 Fabric and 118 Forge-family mixins. The standalone Java 17 compile covered 518 shared production, fixture and test sources with zero errors. An ASM probe read the compiled redirect annotations and matched the generated refmaps to exactly one virtual call in each of the four pinned methods. It also checked the compiled handlers' operand order and unchanged return value. The Indigo module was byte-identical to the nested jar in the pinned Fabric API.

Five separate JVM classpaths exercised the production Mixin discovery plugin with no optional renderer, Sodium alone, Embeddium alone, Indigo alone and Sodium with Indigo. Each selected exactly the available target classes. Resources for missing targets were rejected in every case. The probe and runner are retained in `.codex-tmp/mc1201-abi/optional-offset-pitw9mim`. These checks cover discovery and the binary selectors. Client startup with the mixins applied and visual seam alignment with the optional renderers still await the serial runtime slot.

| Evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `optional-offset-pitw9mim/result.log` | `ce4708b81737895674b0a79ac74ef9e779795fbf0516cb1cf64adbeb62d9e2f3` |
| `ap-fabric-n7gcx_wa/refmap.json` | `6f77530cae28c4ed495b1b3a60575549d44e00f0c1eb0a3b8ad51ef466c4f286` |
| `ap-forge-jopys9q9/refmap.json` | `89339b0ed8099c3cc5fce19ea343e25fc51e363ad0d0435232b76767a85435ed` |
| `test-compile-a1w1bgw_/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |

### Reachable surface light samples

The 1.20.1 queue now applies the light-travel bound from 1.21.1 commit `b389ce6100b07a2f48796ab5bd7e5ac1f711ebcb`. Both 1.20.1 capture paths store `surfaceY + 1` and read block light at `surfaceY` and `surfaceY + 1`. Every eligible edit queues its own captured cell. When the native light-property check detects a change, each neighboring sample must be present and within 15 axis-aligned block steps of the edit at either sampled height. Distance uses the physical captured block for the active sample step. X uses the local periodic image, and Z stays within the band.

At `8b759b8`, the 14-case light suite expected all 961 cells in the square. Its original tests and run remain in the history above. Running the new geometry cases on that queue implementation at `d2e42e7` produced 12 passes and eight failures. After the change all 20 pass on Java 17, including both directions of emission and opacity changes, a material-only edit, the 6,144-edit queue witness and full-capture acknowledgement. The full standalone compile also passes for 518 shared sources with zero production or fixture errors.

| Independent queue witness | Previous cells | Reachable cells including the direct edit |
| --- | ---: | ---: |
| Flat, step 1, adding or removing light or opacity | 961 | 481 |
| Across the seam, two sampled heights at distance 15 and controls at 16 | 5 | 3 |
| Traced leaf position with one reachable control and one distant sample | 3 | 2 |
| Offset edit at the seam and finite rim, steps 2, 4, 8 and 16 | 153, 45, 15, 6 | 53, 14, 2, 1 |

The coarse-sample oracle walks physical sample blocks in a continuous image and uses Minecraft's `BlockPos.distManhattan` for both sampled heights. In the 1.21.1 trace example, a leaf decayed at (2001, 79, -59). The Atlas sample at (2016, 77/78, -48) is already 26 steps away horizontally. The 1.20.1 fixture rejects that sample and retains one at distance 15 for birch-leaf removal. This is lightweight geometry and queue evidence. The first-stop and final-stop save checks on each loader still require native runs. The 1.21.1 retry was pending at this checkpoint.

| Local evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `light-k5fxjqap/junit.log` | `f07aae9ea590a799103b4f957c66f43f4477acac54c155c7a56ea737eb514726` |
| `light-o8q2532p/junit.log` | `816d63f502119cba66af407b0ead531dc8fcc88f51aeb21f4740ea81aec0f269` |
| `test-compile-hfwnz4mr/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |

### Vanilla terrain blend selection with optional renderers

At `c671531`, the production selection plugin disables `LegacyTerrainHandoffBlendMixin`, vanilla section coverage and vanilla occlusion when Sodium or Embeddium supplies the terrain renderer. A Java 17 probe using the compiled plugin passed nine isolated classpaths. Each loader selected the vanilla hooks in its baseline. Fabric selected the optional coverage adapter with Sodium 0.5.12-beta.2 alone and with Iris 1.7.6. Forge 47.4.28 and NeoForge 47.1.106 each selected it with Embeddium 0.3.31 alone and with Oculus 1.8.0. All nine selected the shared sky hook.

The compiled vanilla blend injections inherit `defaultRequire=1` from the required client mixin configuration. The Fabric refmap matches one render-state setup at byte 4 and one shader clear at byte 748 in the 1.20.1 intermediary layer method. The Forge refmap matches the same single sites at the same offsets in both exact installer-patched clients, before their stage callback at 789. Both installer input checksums matched the reconstructed LevelRenderer (Adler-32 `599467a0`).

In the pinned Sodium layer overwrite both vanilla injection sites are absent. Embeddium retains one setup after its terrain draw for the Forge render-stage callback and has no shader clear. The plugin skips the entire vanilla blend mixin for both overwrites. This records classfile and discovery evidence. Packaged startup and actual frame composition still require the serial slot.

The probe, reconstruction script and output are under `.codex-tmp/mc1201-abi/layer-blend-_glm3flt`. The output SHA-256 is `57f19e0856d0dfddda5badee8df35f3d59c6dd352e3f104d55dd6ace5ca33313`.

### Authoritative chunk at eviction

The pinned server-side unload callbacks expose the same live `LevelChunk` that `ChunkMap` next passes to its save method. Fabric API 0.92.12 injects `ServerChunkEvents.CHUNK_UNLOAD` immediately after `LevelChunk.setLoaded(false)` in `ChunkMap.lambda$scheduleUnload$14` (intermediary `method_18843`). Its handler passes the owning server level and the chunk argument from local 5. Forge 47.4.28 and NeoForge 47.1.106 post `net.minecraftforge.event.level.ChunkEvent.Unload` synchronously from the corresponding SRG method `m_202998_`. The constructor stores local 5 directly, and `getChunk()` returns it. The Forge-family public event has a general `ChunkAccess` type and a level from `getWorldForge()`. The server Overworld and `LevelChunk` checks from the load adapter apply here too.

| Unload callback milestone (byte offset) | Fabric | Forge 47.4.28 | NeoForge 47.1.106 |
| --- | ---: | ---: | ---: |
| Compare the holder's current save future with the scheduled future | 9 | 9 | 9 |
| Remove the matching holder from pending unloads | 25 | 27 | 27 |
| Set loaded flag to false | 50 | 52 | 52 |
| Dispatch unload event | After 50 | 67 | 67 |
| Pass the same chunk to save | 56 | 76 | 76 |
| Call server-level unload when applicable | 94 | 114 | 114 |
| Request light-engine chunk-status removal | 106 | 126 | 126 |

A changed future reschedules the unload. A failed matching-holder removal or a null chunk skips the event. The loaded setter only writes a boolean on all three targets, so synchronous reads of the supplied chunk's palettes, heightmaps and block states still see completed edits. Earlier, `processUnloads` removed the holder from the updating map and moved it to pending unloads. The unload executor queues its callback for the owner-thread drain. A later `getChunkNow` depends on the lookup cache or visible holder and cannot guarantee reacquisition. On the Forge family, the checked client and server installer patch entries for ChunkMap, ServerChunkCache, LevelChunk and ServerLevel are byte-identical.

These are eviction hooks. An ordinary save can write resident chunks without firing them. The callback observes the object before later subscribers and the subsequent save attempt. It gives no evidence that block light has finished publishing or that neighboring chunks remain resident. Current 1.20.1 callbacks register chunk load and level unload. The recapture queue's pending and deferred sets combine direct and lighting work, and its final drain can already consume a missing cell. An exact flush of pending direct edits would need to account for those boundaries before acknowledging work. The native first-stop result and the cause of the 1.21.1 deficit are still open.

Binary reconstruction, event disassembly and the ordering verifier are retained under `.codex-tmp/mc1201-abi/chunk-unload-ktq_45ir`. The verifier output SHA-256 is `37feed29f2a9a2347e34f74716b45eb6727b88f00c2560b6d86eeadd7f2f5cfa`.

### Published block light and exact save-time terrain edits

The Java 17 port incorporates the two Atlas behaviors from 1.21.1 revisions `f9ac35d` and `d13401321b10781746fd6844b7f1231855f8af47`. The 26.x reference remains `815eed302feeb215adb0ea7913bd57fe6be9d3b7`. The former distance-based behavior and its historical tests are recorded above at `c671531`.

A successful surface, side or layer edit queues its own terrain cell. The 1.20.1 light engine schedules a separate owner-thread callback through `ServerChunkCache.onLightUpdate`. The new strict injection runs at the return of that scheduled method, after vanilla's holder notification. Block publications coalesce by chunk. The service processes up to four chunks per tick and drains pending publications at stop. It compares available light at the stored surface and the block above it, preserves packed terrain fields, skips missing layer storage and skips a resident owner whose lighting is incomplete. Fabric uses native state emission. Forge and NeoForge use their position-sensitive `IForgeBlockState.getLightEmission(BlockGetter, BlockPos)` through the common Forge-family bootstrap.

The common save hook inspects the actual `ChunkMap.save` argument at entry. It samples only pending or deferred cells whose captured block belongs to the supplied completed chunk. It accepts both `LevelChunk` and a completed chunk wrapped by `ImposterProtoChunk`. It acknowledges each exact cell after sampling succeeds. A normal recapture can use the completed owner retained by the lighting view after demotion. If both lookups lack a completed owner, the edit is parked during play. At final drain its missing Atlas cell remains the durable retry marker.

| Actual 1.20.1 ABI | Fabric | Forge 47.4.28 and NeoForge 47.1.106, each inspected |
| --- | --- | --- |
| Owner-thread light callback, single return at byte 25 | `method_14118(SectionPos, LightLayer)` | `m_184023_(SectionPos, LightLayer)` |
| Save entry, argument is ChunkAccess | `method_17228` | `m_140258_` |
| Ordinary eager-save call / unload-save call | bytes 75 / 56 | bytes 80 / 76 |

The compiled Fabric and Forge refmaps resolve the light and save selectors to the pinned binaries, including the full-save method reference. The standalone Forge Mixin processor warns when validating the synthetic callback against the declaration classpath. Its generated mapping and the callback's executor binding were checked in both patched classfiles. Both processors completed with zero errors. All 518 shared production, fixture and test sources compiled on Java 17. Separate adapter compilations passed for Fabric (12 sources), Forge (10) and NeoForge (the same 10 Forge-family sources).

The focused light/queue suite passed 14/14 and the broader Atlas suite passed 95/95, with overlapping cases. A separate three-case Java 17 witness exercised the actual service and Atlas with controlled Minecraft world, chunk and light collaborators. It established the following outcomes.

- An ordinary full owner sampled a pending edit before a second sample threw. The first cell retained its new stone color and height, and the deferred second cell survived. A wrapper retry acknowledged the second cell. Unrelated cells across both chunk boundaries, a clean cell and duplicate saves behaved as expected. An unfinished proto owner acknowledged nothing.
- When the full lookup failed, a completed owner from the lighting view supplied terrain. A second owner available only as an unfinished proto left its cell queued. Final drain invalidated only that missing cell.
- With a surface and upper sample spanning two light sections, missing published data and an unready resident owner each preserved the stored light. Published upper light, emission addition/removal and published zero updated the light while retaining direct terrain work. An absent Atlas cell stayed absent.

The fixture and its Java 17 runner are in `.codex-tmp/mc1201-abi/published-save-yxyjfk0f`. Run its `service-check.py light` with the same JDK and input arguments as `diagnostics/check.py light`. Mockito and its dependencies are local witness tools. The production JAR and Gradle dependency graph have no dependency on them.

| Independent native gate still pending | Disk acceptance |
| --- | --- |
| Fabric 0.16.14 with Sodium and Iris | First disconnect and final shutdown each contain 262,144/262,144 cells, and reopen loads the complete disk Atlas. |
| Forge 47.4.28 with Embeddium and Oculus | Same assertions in a fresh, separate profile and save. |
| NeoForge 47.1.106 with Embeddium and Oculus | Same assertions in its own profile and save using the identical Forge-family candidate hash. |

During each loaderâ€™s native visual review, inspect the noon view where live water meets the Atlas. Retain a capture showing open water on both sides of the handoff and record whether a dark arc follows that boundary. The arc was observed on 1.21.1 at `d134013`. Its `ring_surface.fsh` and the 1.20.1 shader at `8ab883d` share Git blob `17e58ef34162d36fb22b9c4c3b5a00d465e477ff`. The 1.21.1 same-scene shader A/B and all three 1.20.1 visual observations are pending.

The packaged Fabric/Iris recovery on 1.21.1 is cross-version provenance. The native 1.20.1 results await the serial host.

| Evidence under `.codex-tmp/mc1201-abi` | SHA-256 |
| --- | --- |
| `light-1jim_t7x/junit.log` | `58e8ed1ae4e57c43678cafa36c39b69f3bbdf0e57148e8295e707417b10e47b7` |
| `atlas-dlq1bism/junit.log` | `b65c9d898ac6920da2dfd21b3ee945e1f8462961d84bdc79f343759844b6e326` |
| `light-649n7t1g/junit.log` | `d28eda49363e02547803f55ef13b65293b46433af33bd37f9f2141e2592ef5ec` |
| `published-save-yxyjfk0f/ServiceWitness.java` | `a33e4ec0f4e00bcc7cd0767f08a4fc00d3777f5195bd466e16a1dc74ee52f790` |
| `published-save-yxyjfk0f/abi.txt` | `3b07de9b46bca050cce6d3d82e832e15f00912bb7dc484e89523ba681a4370d1` |
| `test-compile-bkqjwrzh/javac.log` | `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66` |
| `ap-fabric-swifxp1g/refmap.json` | `fa2d94af90abf75a4cce00a1f9cc3713319e5c9483dc29981bc85078763a6815` |
| `ap-forge-qdtngm_s/refmap.json` | `1525d81b4d726d17d8839bb4d3ab69d745e5a115e0c263417db6ec8b78a8181a` |


### Water ramp, saved Sodium Low view and Distant Horizons

The 1.21.1 shader-only Fabric A/B in `df7167fef5cbf593b0429bb2d0f5f84d1de6a14f` measured a noon open-water trough/adjacent luma ratio of 0.299 before the correction and 0.853 after it. The 1.20.1 shader now shares Git blob `000db3612fec9b02c14d4598007385370d8c01d9` with that commit. The changed expression restores water color in the last fifth of the settled proxy ramp. At 12 chunks the legacy span is 88.32â€“130.56 blocks and restoration is 122.112â€“130.56. The former color ramp began at 164.35. Java 17 profile checks covered Low, Medium and High at 6, 12 and 28 chunks. Vanilla and the Sodium/Embeddium and Iris/Oculus uniform adapters pass the same handoff components. The Iris deferred Atlas draw uses the same surface shader. The source contracts cover water backing alpha and the weather and streaming paths. Repeat the noon handoff views on each native loader, retain the rain and incomplete-coverage controls and compare open water in the same scene.

The packaged 1.21.1 Fabric/Sodium comparator is `b15sf05/walls/run/run-walls/screenshots/atlas-walls-low.png` (1280Ã—720, SHA-256 `9e5a24c48e6926487f5c5def7e535bcf77a1f133858e98270fc5a478475ea86c`). The 1.20.1 optional visual smoke takes a ninth capture at Creative player feet (28.5, 64.0, 11.5), yaw/pitch 0Â°, Low, 10 effective chunks, clouds off and HUD hidden. Both use seed -2162056627494116761, circumference 2048, width 128 and wall height 160. The new stage waits for at least 160 consecutive settled ticks and a ready display. It records the current render pass's compiled-section check, combined chunk-window proof and both floor uniforms. A settled floor spans 160/160 blocks; a 0/0 floor is recorded alongside the screenshot and fails the verifier after the disk checks. Compare geometry relative to the player because the target world generator can differ.

Bytecode from Sodium 0.5.12-beta.2 and Embeddium 0.3.31 shows each manager stores the result of its collector's `createRenderLists()` in the field returned by `getRenderLists()`. The existing hooks capture `isBuilt()` at visitation and consult the coverage attached to that active list. The native runs still need to demonstrate a settled result at this pose with actual terrain in frame. Exact LevelChunk identity, two distinct game ticks, and the adjacent-fringe checks remain part of the window proof.

For DH 3.3.3/API 7.2, use a stopped private Overworld DB copy. The pinned runtime creates a compound primary key on `FullData(DetailLevel, PosX, PosZ)`. Check the 64 required occupied keys with the following read-only query on the copied database.

```sql
SELECT COUNT(*) FROM FullData
WHERE DetailLevel = 0 AND PosX BETWEEN 0 AND 31
  AND PosZ BETWEEN -1 AND 0 AND LENGTH(Data) > 0;
```

This query counted 14 keys on the 1.21.1 cold control and 64 on its primed control. For 1.20.1, prime bounded slices in a disposable copy if needed, release tickets, stop cleanly and retain the DB hash and integrity result. For the independent handoff run, enable `ringworld.captureAtlasWalls` and `ringworld.captureDhHandoff` on a clean copy with the primed DB. This stage holds Medium until the matching DH display revision is ready and a complete scene has drawn, under the existing 9,000-tick timeout. Require the reader's 1,024/1,024 chunk and 262,144 surface sample counts, the distinct source selection and flat-render cancellation markers, and the `atlas-walls-dh-medium.png` capture. The server Atlas and DH placeholder cannot satisfy the complete-source identity check. Fabric, Forge and the identical Forge-family artifact on NeoForge still require separate native evidence.

Lightweight reproduction uses `diagnostics/check.py dh` (6/6), `handoff` with the Java 17 JDK and verified inputs documented above (42/42), `test-compile` (518 sources), and `diagnostics/glsl.py` (8 core programs and 12 optional pairs). Evidence under `.codex-tmp/mc1201-abi`:

- `water-handoff-ae80bihi/profiles.log` SHA-256 `8c5abecd6158d1766f1ee0444eb3f76c661ee788d3cb85d2d9b6fcccbee9cc92`.
- `handoff-x0b7f0vc/junit.log` SHA-256 `88a0ebef1f9a405a890a9ac72942627304e71724a8d08b4f1572446e8e77bae3`.
- `test-compile-2g40ao9j/javac.log` SHA-256 `a570f01b8a50cb7846da067d53d6913726b9b41b31e26738cbbc55ef49f73b66`.
- `dh-2qi48pq3/junit.log` SHA-256 `4408829bec2cf3903ef184a2d8e91531bdcd8afaec68a40a88623531583071fa`.

### Which 1.20.1 collector visits are visible

At `392211f`, the proof is attached to the active draw list, but the hook admits rejected sections. The two target binaries have the same acceptance path.

| 1.20.1 binary | SHA-256 |
| --- | --- |
| Sodium 0.5.12-beta.2 | `48e11f72ebd44fcc233e9fc199be43a28feb78e80c6ddc723d6e8a0ddbc21c0b` |
| Embeddium 0.3.31 | `eed3d1325f2acc2fd4e69bb495e5ccb91d962126ac5330f0582ebc2a3daf47fb` |

`OcclusionCuller.visitNode` stamps a section at bytecode offset 10 and enqueues it at 20. After dequeue, `processQueue` computes `isSectionVisible` from render distance and frustum at 20, saves the boolean in local 8, and calls `Visitor.visit(section, boolean)` at 30. A false result skips neighbor traversal at 37–40. The in-world camera section receives an explicit true at `initWithinWorld` offsets 49–50. Inside `VisibleChunkCollector.visit`, the false branch at 43 skips geometry insertion, while both branches reach rebuild processing at 61. Accepted sections with no geometry flags also skip insertion, so observing only geometry insertion would miss accepted unbuilt sections.

RingWorld's HEAD injection ignores the boolean. A rejected non-air unbuilt section inside the proxy hole can block the settled proof. A list containing only rejected visits can also satisfy the current “observed list” flag. The three existing `SodiumListCoverageTest` cases exercise readiness after a visit has been recorded. They do not test how visits enter the proof. A target regression needs both a rejected-only list and a mixed list with an accepted built section plus a rejected unbuilt section. An accepted unbuilt non-air section must continue to block the hole.

On both binaries `createRenderLists` returns a new list, the manager stores it in `renderLists`, and `renderLayer` draws that field. On a frame that reuses the list, RingWorld re-evaluates distance using the current camera against the first-build status recorded when the list was collected. Native readiness and the saved-view result on 1.20.1 remain open. The 1.21.1 adapter at `c9b9367` uses a different, single-argument visit signature. Its fixed-Medium DH run `b15ds01` independently observed complete source selection and flat-render cancellation on NeoForge.

The Java 17 disassemblies are under `.codex-tmp/mc1201-abi/collector-dl7h8niv`. To reproduce, run `javap -p -c -classpath <pinned-jar> <class>` for `me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller`, `chunk.lists.VisibleChunkCollector`, `chunk.lists.SortedRenderLists`, `chunk.RenderSectionManager` and `SodiumWorldRenderer` (the last four names are relative to `me.jellysquid.mods.sodium.client.render`).

### Boolean-aware Sodium and Embeddium collector

The packaged 1.21.1 Fabric control at `c9b9367` reported a complete streaming window on Low, Medium and High, with textured shoreline/water and the near-camera triangle gone. The 1.20.1 hook now forwards its own two-argument collector's visibility boolean. Coverage discards rejected visits before marking a list visible or recording first-build gaps. Accepted unbuilt sections still block a non-air proxy hole. The original Low camera, collector-owned draw list, current-eye test, LevelChunk identities, two-tick first proof, and fringe guard are retained.

Java 17 compiled 518 shared production and test sources against the pinned Fabric inputs and 370 shared sources against the Forge-family inputs, with zero diagnostics in either pass. On each binary, `javap -p -c` confirmed that `processQueue` passes the visibility result and that the compiled RingWorld callback forwards the boolean in local 2 to `SodiumListCoverage.visit(ZIIIZ)V`. The two new cases cover a rejected-only list and a mixed list where the same unbuilt section is first rejected, then accepted. The accepted section blocks for non-air and permits the existing empty-section exception. A scratch control removed only the visibility guard. It failed both new cases and passed the other three. All five passed with the guard. The complete `diagnostics/check.py handoff` suite passed 44/44.

Evidence under `.codex-tmp/mc1201-abi` includes the old-policy control source and logs in `collector-filter-iu5_zr_4`, the shared compiles in `test-compile-v_ygm9jy` and `shared-forge-k0h3hr8w`, and the focused results below. The native 1.20.1 Sodium Low and Embeddium comparisons still require their isolated runtime slots.

- `handoff-abbgk96p/junit.log` SHA-256 `7dbfe92f9fddaf718fa6ebc45b9d45ce27ae17f7a4d438fc82035364ba4225a8`.
- `collector-filter-iu5_zr_4/Fabric-callback.txt` SHA-256 `1b1f25186d96a1fba59a7a55b1c77fd479ee0ec647376644e1fe7138d0ecb66f`.
- `collector-filter-iu5_zr_4/Forge-family-callback.txt` SHA-256 `52ab6f3783d1b799bc2a7c3a79977f47e4676584b628b6890f1217acdb71aec1`.
- `collector-filter-iu5_zr_4/old-policy.log` SHA-256 `f87a94b03bda6321449d4c6510e63da2c35a87794a816e5213ddb6508fee35be`.
- `collector-filter-iu5_zr_4/visible-policy.log` SHA-256 `5bf8c82a7c3b1843e0159aa1baeb11c177ec143ae5944ddf115120a857adf978`.

### First Java 17 Gradle build and packaged Fabric startup

Started from `5e4e421`. The Loom run DSL shadowed `rootProject`, and the two pinned optional renderer inputs require Loom 1.9.2. The rebuilt Fabric graph uses the official Gradle 8.11.1 distribution, an isolated writable Gradle home, Java 17, and a single Gradle worker. First Fabric JAR SHA-256 `a43db92be4a9bb2a3958ca530edd0035b85ec41960cbcbc07b9ee53f1fffba87` reached the integrated server. The strict light callback failed to apply because its synthetic named method survived refmap processing. The native Fabric remapped game exposes `method_14118(SectionPos, LightLayer)`; the corresponding legacy SRG mapping is `m_184023_`. The corrected injection accepts the named and two production names and requires exactly one match. It still runs at the return of the owner's scheduled callback.

The first Gradle suite passed 826/827. A corrupted saved outside-building option silently enabled the policy through DFU 6's lenient optional-field decoder. The replacement codec defaults only a missing key and preserves the existing encoding for both valid values. The repeat Fabric build passed 827/827 across 146 test classes. Replacement Fabric SHA-256 `063e8300edee60ce2352ba11211144bbbca297c5c54d71adae1a07b8380fb741`. Both archives carry the beta identity, matching MPL license, Java class major 61, intermediary manifest, and common/client refmaps. Local evidence is under `.codex-tmp/native-5e4e421` and the failed packaged profile is `backports/mc1.20.1/fabric/.codex-tmp/optional-visual-smoke/f01`.

### Packaged Fabric lifecycle and legacy Forge startup

The Fabric `063e8300` candidate completed its nine-capture native run `f02` with a partial draw at 82,176 cells and a complete 262,144-cell draw. First disconnect independently decoded 262,144/262,144 cells at revision 455, server reopen logged 262,144/262,144, and final stop independently decoded 262,144/262,144 at revision 470. Both stopped files have world identity 10239972198775597366. The exact Low pose reported compiled sections, a complete window and 160/160 floor after 160 ticks. The screenshot is dark. Independent region decoding at (28,11) found stone throughout Y63–67. The closest air column above water with six forward water cells is (31,18). The next fixture retains the exact capture and adds a tenth at feet (31.5,64,18.5), the same rotation, and independently checks eye air and water below.

The authored light changed from 0 to 15 and back to 0 at (1024,63,0). Its two radial-up night screenshots were byte-identical with the large replacement star centered on the sample. The revised fixture aims at the same cell from a quarter turn away and waits for the selected GPU revision. The first client began world creation during its initial resource reload and logged 46 model-manager exceptions before the block atlas loaded. The revised fixture waits for the title overlay to clear.

First legacy Forge reobfuscated JAR `5cfeef299535c954d54c557246346748888b6b263876a5a30ebd15f412998594` carried Java 17 classes and 101 mapped mixin classes. The legacy Gradle plugin requires `addModdingDependenciesTo sourceSets.test` for the separate test classpath. Raw Forge JUnit then passed 824 cases. Three decoder cases could not initialize their shared fixture because Forge Bootstrap starts the network event bus and plain JUnit lacks the ModLauncher-generated `NetworkEvent` constructor. Fabric ran all 827. This is a Forge test-launch limitation.

The subsequent Forge-family `1420a829` packaged client failed during item bootstrap both with Embeddium (`ge02`) and without it (`g01`). The exported transformed MapItem references Mixin's missing `org.spongepowered.asm.synthetic.args.Args$1` from RingWorld's banner hook. The typed replacement maps only banner X. Surface-noise and positional-random calls now invoke the same target once with mapped X/Z and original Y, preserving the original per-call scales. All RingWorld uses of this generated Args helper have been removed. The recovered serial run uses Fabric SHA-256 `c895aa5b4d7172f000b72d92097c595edd81553f666d86ca5e4dd03c72920ce0` and Forge-family SHA-256 `1f8d5216e053dc2cc1c4077e029ebd79bbcac0f88faff12eca70fa8741e18b30`. Both archives passed the license, beta identity, Java class, shader and refmap checks.

### Packaged camera fixture on the Java 17 clients

Forge 47.4.28 with Embeddium 0.3.31 reached the disposable integrated world in `ge03`. At tick 3,519 the client had fallen from the requested Y=120 to Y=43. Its flight ability was granted and inactive. The read-only render-thread probe is retained in `.codex-tmp/native-5e4e421/fixture-probe`. The updated fixture acknowledges creative flight on the client and retries a displaced pose up to three times. Both the exact original Low camera and the nearby open shoreline control remain required.

Java 17 build log `.codex-tmp/native-5e4e421/build-08.log` records both production assemblies and the Fabric fixture contract. Archive checks covered Java class major 61, loader metadata, MPL license, shader and refmaps. Candidate SHA-256 values are `b1435041307780ce09d1b1c50ad619ec4f9c20b505ebfa18f45a090043a1d129` for Fabric and `51c0ddec8ad4b97784c157cdf671c3b0a2f4b26252f979b90721af2d66a25d6a` for both Forge-family installs. The local copies are in `.codex-tmp/native-5e4e421/candidates/{fabric,forge}-05/`.

### Three independent installed-loader checks at 0b8fe5f

Each packaged game generated a fresh 2048×128 Atlas, displayed a partial preview, saved on normal disconnect, reopened that same world, and stopped normally. The independent v11 reader checked the first and final files against the saved layout and world identity. All six files contained 262,144/262,144 cells, and all three server reopen logs reported 262,144/262,144. The world identity was 10239972198775597366. The two Forge-family installations used the identical candidate above.

| Installed client and renderer | Disposable run | First/final revision | Original / shoreline Low window at 160 ticks |
| --- | --- | --- | --- |
| Fabric 0.16.14, Sodium 0.5.12-beta.2 | `fs02` | 570 / 582 | incomplete / complete |
| Forge 47.4.28, Embeddium 0.3.31 | `ge04` | 494 / 503 | complete / complete |
| NeoForge 47.1.106, Embeddium 0.3.31 | `ne02` | 574 / 581 | complete / complete |

Each run retained ten captures and a separate first-disconnect disk. Find the logs, images and `native-evidence.json` in `backports/mc1.20.1/{fabric,forge}/.codex-tmp/optional-visual-smoke/<run>/`. The external verifier rejected `fs02` on its original Low camera at (28.5,64,11.5). The eye was inside natural stone. The open-water control at (31.5,64,18.5) retained rotation, render distance and quality, and showed textured water without the opaque triangle on all three clients. The on/off image difference for each Forge-family client was confined to the lamp at image coordinates [624,656) × [343,372). These views cover the Low safety floor and authored block light. The higher-altitude live/Atlas water boundary has a separate projection check.

### Shader-pack target and initial DH visit

The installed Fabric/Iris/Sodium (`fi01`), Forge/Oculus/Embeddium (`go01`) and NeoForge/Oculus/Embeddium (`no01`) clients each selected Complementary Reimagined r5.10, SHA-256 `4a61c33c87a7febe7ce898c51ca233683cd1d9854dd8fb7b0d039c88dec2fca2`. Each logged a draw into the lit terrain target and retained Low, Medium and High views of the same night shoreline. Mean absolute RGB-channel differences against Fabric were 0.19–0.48 on a 0–255 scale. The pack logged unknown optional expression variables on the target APIs. All three profiles completed with the pack active.

The first bounded Fabric DH visit (`fdprime01`) cancelled flat DH rendering in the active ring and retained six altitude captures. The four forced slices were released. Its stopped SQLite database passed integrity checking, with nonempty detail-0 data in 62/64 in-band sections and hashes for 980/1,024 chunks. The two empty sections at (26,-1) and (27,-1) and all 44 missing chunk hashes are in the final 512-block slice.

A second bounded visit (`fdprime02`) started with the stopped partial database and held only the final slice for 35 seconds before normal release. The resulting database passed SQLite integrity checking. It contains nonempty detail-0 data at every in-band section (64/64) and a native chunk-hash row at every in-band chunk (1,024/1,024). The stopped file SHA-256 is `c9d6ca8d4fa12832cfef109716e1c71fda9778abc122b056e8cf72d0aec0273d`. The SQLite backup for isolated client copies has SHA-256 `b9f42d4ff0f0c817ffff529bb448c4265648c75d792e93731c9a6097ab7c8db2`. The fixed-quality client fixture separately checks renderer selection.

### Legacy star blending on the radial-up view

The installed `fnoon01` noon capture showed a black square around the small star. The Java draw requests additive destination RGB, but applying the target ShaderInstance with no blend declaration overwrote that state. The `fsun01` diagnostic archive differs from the native candidate only in `ring_star.json` (archive SHA-256 `96d159dd55f9da5e38a6b78131dabd79178f0eaf93c5239854c7bf7ef4ed7147`). In the same radial-up scene the black corner pixel (630,350) changed from (1,1,0) to (52,80,135), the bright center remained visible, and the neighboring exterior pixel (655,355) stayed (51,78,135). The production shader declaration now uses the same additive RGB and alpha factors as the Java draw. The shader contract checks each declared factor.

### Same-scene noon water comparison

The native projection copied the stopped `f02` world on each loader, set noon, held the camera at (512,120,0.5) with 12 chunks, and required the full drawable window before capturing tangent, handoff and radial-up views. The saved region has water at Y=62 throughout the 272-block centerline west from the camera at the 16-block sampling interval. In the 1280×720 handoff frame, for each x from 610 to 666, the comparison found the darkest pixel in rows 509–524 and divided its luma by the median at rows 7–9 pixels above and below it. The reported value is the median across those columns. Luma uses coefficients 0.2126, 0.7152 and 0.0722 on RGB.

The same-camera legacy control `fold01` differs from the Fabric candidate only in `ring_surface.fsh`, taken from the parent of `392211f`. It reproduced the broad dark arc at a ratio of 0.3080. With the ramp correction the ratio was 0.7792 on each of Fabric `fnoon01`, Forge `gnoon01` and NeoForge `nnoon01`. The broad opaque band cleared while a narrower water boundary remained visible. The three handoff screenshot SHA-256 values are `839bbf065692537a25e0012a11051042060abd72d91c82ef85b409070990fc7d`, `ce6af61bb8fa3d3a921736922ba9a5f106e7cd3c92705f03ea715837b7b8223d` and `5dcf707a9ef480651990bf22255c488898dda486efafbee3beb75f034765bdae`. The old fragment control screenshot is `a791b901a50bfa85f391d7f4802964ddcdb30c73fc26b4f7c28506d112fa1c56`.

### Timing of the original Sodium Low camera

The fresh `fs03` repeat captured the same false window as `fs02` at 161 ticks. A read-only native Java 17 agent inspected the active terrain list on the render thread. At feet (28.5,64,11.5), 52 accepted nodes had yet to build midway through the hold. Ten remained at the last observation before the fixture moved. The listed native sections still reported `isBuilt=false` and flags zero. Independent saved-section palettes for (6,0,3), (5,1,3) and (-4,1,3) contain water and solid blocks. At the nearby shoreline the count reached zero and the window completed. The separate `fsstone01` saved-login trial was displaced to Y=79 by native login and does not qualify the original pose.

The fixture now logs its observation at 160 ticks and stays at the requested pose until the same visible-section and streaming-window proofs succeed, with a 600-tick limit. A timeout fails the fixture. The renderer still blocks an accepted unbuilt nonair section. The original failures and raw trace are retained in the corresponding game roots and `.codex-tmp/native-5e4e421/fixture-probe/fs03.txt`.

### Replacement production JARs at 8eb4db7

Java 17 build log `.codex-tmp/native-5e4e421/build-09.log` records `:fabric:build :forge:assemble :forge:test` with the Forge test selection restricted to `RingSkyRenderingSourceContractTest` and `RingOptionalVisualSmokeSourceContractTest`. Fabric ran 828/828 across 146 classes. The replacement Fabric SHA-256 is `71cbaa68d2d61612165ee58698ebb8a986025f8e8a80f1d15cd86e8dc1f28d26`. The Forge-family SHA-256 is `195406ef3869aa7570c838f3c1ad1417d5133f771bad1da2e344e0a12ada6b39`. In each archive the only changed entries from the prior candidate were the star shader declaration and two classes of the opt-in visual fixture.

| Installed candidate | Fresh UI run | First/final revision | Original / shoreline Low settled ticks | Fixed-quality DH run |
| --- | --- | --- | --- | --- |
| Fabric 0.16.14 | `fs04` | 502 / 512 | 232 / 160 | `fd06` |
| Forge 47.4.28 | `ge05` | 503 / 510 | 160 / 160 | `gd06` |
| NeoForge 47.1.106 | `ne03` | 589 / 596 | 160 / 160 | `nd06` |

All three fresh UI runs passed the ten-capture external verification. First and final disk payloads each contained 262,144/262,144 cells, and each server reopened the same complete Atlas. The first 160-tick Sodium observation retained its conservative floor. At tick 232 the identical pose passed both section and streaming-window proofs at 160/160. All six final Low captures passed those proofs. The lamp on/off difference on each client was confined to [624,656) × [343,372).

Each separate DH 3.3.3 run copied the verified database into its own disposable world. Each logged flat-render cancellation, placeholder selection, real-reader completion for 1,024/1,024 chunks and 262,144 samples, then terrain selection and a completed Medium draw of 262,144/262,144 cells. Each retained its own `atlas-walls-dh-medium.png`. No quality change interrupted the reader.

### Full Forge plain-JVM test bootstrap

On the Java 17 Forge 47.4.28 test classpath, the absence of ModLauncher event transformations prevented initialization of the section-decoder test class. A Forge-test-only JUnit extension registers the two required listener lists through public event constructors before Minecraft bootstrap. The three original decoder cases and assertions remain intact. The unfiltered Gradle 8.11.1 invocation `gradle -p backports/mc1.20.1 :fabric:build :forge:build` completed successfully. The module XML reports each contain 828 tests across 146 classes with zero failures, errors or skips. The build log is `.codex-tmp/native-5e4e421/build-10.log`. Both resulting production archives match the replacement hashes above and exclude the test extension.

### Final noon and rain projections on all three packaged clients

Each final candidate took tangent, handoff and radial-up captures at noon and in rain from the same stopped 2048×128 world. Each 12-chunk view required a complete 2-D drawable window. The table uses the central-water measurement defined above. The two Forge-family legacy controls used the same diagnostic archive, SHA-256 `b93c97adba317e3efffb3faf626b90541920bb848ce79fb16a521a087c6c0fba`, with only the old water fragment substituted. The earlier Fabric control and its source comparison are retained above.

| Packaged client | Legacy control / corrected noon / corrected rain | Legacy / corrected water luma ratio | Noon handoff average / maximum (ms) | Handoff frames over 50 ms |
| --- | --- | --- | --- | --- |
| Fabric | `fold01` / `fnoon06` / `frain06` | 0.3080 / 0.7790 | 96.69 / 266.04 | 38 of 102 |
| Forge | `gold06` / `gnoon06` / `grain06` | 0.3078 / 0.7804 | 98.73 / 270.64 | 38 of 99 |
| NeoForge | `nold06` / `nnoon06` / `nrain06` | 0.3078 / 0.7809 | 8.46 / 21.08 | 0 of 1,181 |

The corrected daytime water still has a narrow visible transition. In all three noon radial-up frames the former black corner at (630,350) is (52,80,135), the star center at (640,360) is white, and the neighboring exterior at (655,355) is (51,78,135). Across all six views per loader the average frame intervals were 94.91–98.72 ms on Fabric, 93.75–100.96 ms on Forge and 8.42–9.02 ms on NeoForge. These are local integrated-server fixture observations.

A Java 17 read-only sampler on the two legacy-water controls observed the active 1280×720 window with VSync enabled and a 120-frame limit. On Forge, 674 of 726 render-thread samples were in GLFW buffer swap and two in the frame limiter. On NeoForge, 41 of 701 samples were in buffer swap and 470 in the frame limiter. The exact window state and stacks are retained at `.codex-tmp/native-5e4e421/fixture-probe/{gold06,nold06}-frames.txt{,.window}`.

### Packaged dripstone model and selection shape across the seam

The copied-world fixture placed upward tips at canonical X=2045, 2047 and 0, all at Y=180, Z=26. The integrated server confirmed all three block states. The server login was at (2047,179,20.5) and the render-thread player used presentation X=-1. The actual client images were consequently X=-3, -1 and 0. Both outer tips had native canonical offsets (-0.125,+0.125) in X/Z. The middle control had (+0.1166667,+0.125). Raw seeding on presentation coordinates instead produced (+0.125,+0.125) and (-0.1166667,-0.125) for the two negative X images.

In each Low, Medium and High capture the brown tip pixels (red > green >= blue) were measured over rows 355-398 in the 1280x720 image. With the three tips at the same Z, the ratio of left-to-middle horizontal centroid distance to left-to-right distance is expected to be (1 - 0.241667)/3 = 0.25278. The observed range was 0.25170-0.25176. This distinguishes the displaced middle control from equal spacing. The native shape probe measured the client's selection bounds for each image independently of the rendered model. The observed X/Z center shifts matched the native offsets seeded at the canonical positions.

The isolated runs were Fabric default model tessellation (`fdv06`), forced Indigo (`find06`), Sodium (`fds06`), Forge vanilla (`gdec06`), Forge Embeddium (`gde06`), NeoForge vanilla (`ndec06`) and NeoForge Embeddium (`nde06`). On the first Forge vanilla run the screenshots and native decoder checks passed. Its initial selection probe queried X=2045 on the client and encountered void air. Subsequent probes derive the image from the live player X. The independent Forge vanilla repeat (`gvan07`) passed all three shape checks and the three screenshot ratios. Both Forge-family clients also ran the original three section-decoder JUnit cases in the integrated game and passed 3/3 each. The native test and package-access bridge were attached only to the fixture JVM. Evidence is under `.codex-tmp/native-5e4e421/{fixture-probe,decoder-native}/` and the corresponding profile roots.

### Final daytime shader-pack views

At fixed daytime 6000, Fabric (`fiday06`), Forge (`goday06`) and NeoForge (`noday06`) each selected Complementary Reimagined r5.10 and recorded a RingWorld Atlas draw into the lit terrain target. The profiles retained separate 1280x720 Low, Medium and High views from feet (31.5,64,18.5). The installed stacks were Iris 1.7.6 with Sodium 0.5.12-beta.2 on Fabric and Oculus 1.8.0 with Embeddium 0.3.31 on both Forge-family clients. The stopped NBT files retained DayTime=6000 and doDaylightCycle=false. All nine views showed the wall, water and reflections. For matched quality, the mean absolute RGB-channel difference from Fabric was 0.85-0.91 on Forge and 0.82-1.12 on NeoForge, on a 0-255 scale. The earlier night series is recorded separately above.

### VSync control and final local artifacts

The final Fabric and Forge candidates repeated the noon projection with the VSync option disabled in disposable profiles `fvs07` and `gvs07`. The read-only window probes confirmed VSync off, window active, 1280x720 framebuffer and 120-frame cap. In the same handoff view, Fabric averaged 8.44 ms over 1,184 intervals (maximum 20.16 ms) and Forge averaged 8.44 ms over 1,183 (maximum 14.71 ms). Across all three views Fabric recorded zero intervals over 50 ms out of 4,553 and Forge zero out of 4,574. The render sampler observed GLFW buffer swap in 40/726 Fabric and 47/726 Forge samples. Disabling VSync removed the long stalls in these matched runs. The larger default-VSync timing difference on this host remains part of the acceptance record. The observations do not establish its underlying display or driver cause.

The local qualification directory is `dist/qualification/beta15-mc1201-8eb4db7/`. It holds the two exact installed JARs, `SHA256SUMS.txt`, the primary visual contact sheet `views.jpg`, the nine shader-pack views in `shaderpack-day.jpg`, and `qualification.json` (SHA-256 `919a65f511ef92a6c8676874ec4d03be3dfd87626a47674ee7119a3e6b44a737`). That JSON inventories the local paths, JAR and screenshot hashes, retained disk files, window and sampler evidence, native decoders, and water controls. Run `python .codex-tmp/native-5e4e421/verify_final06.py` from the dedicated worktree to recheck the retained qualification. Per-profile inputs and launch arguments are in the individual game roots. The evidence covers the focused 2048x128 packaged/integrated checks on Windows. Public staging, production-size saves, dedicated multiplayer and performance on other systems fall outside this run.

### December 4 VSync qualification

The original 8.46 ms NeoForge result in this ledger used the enabled option. A later exact-JAR replay measured native WGL interval zero despite that option. The replacement at `9ac25d5` restores the saved preference on the Forge-family loading overlay handoff. Its SHA-256 is `387220fae1f63bdbfbe2ddc26d043f5b36517d4b4034ee6428b698bc5192c736`. Fabric retained its prior SHA-256. With interval 1, all three actual clients measured about 16.66 ms at 60 Hz. The historical long buffer swaps on Fabric and Forge did not recur under the observed display-on conditions. The [VSync qualification](VSYNC_QUALIFICATION.md) describes the scope, native controls, and independent gate.

### December 5 first-join qualification

The [first-join qualification](FIRST_JOIN_QUALIFICATION.md) records the corrected pause entry, Forge-family HUD, deferred metadata recovery, silent profiles and dry-camera placeholder controls for the separately frozen local candidate at `9911ad2`.

### December 5 streaming-depth movement qualification

The stock `9911ad25404ccfd8bfd8472cfdbdd8bb19b8102d` runtime drew a blue sheet over a loaded test shoreline during movement. The corrected `ee5a6dd143849544047d11253933bef9a5b8999e` runtime preserved loaded grass, gravel and water across eight strafe frames on each Windows loader. Both Java 17 build graphs passed 828 of 828 tests. A decompressed JAR comparison found one changed entry per loader, `assets/ringworld/shaders/core/ring_surface.fsh`.

| Runtime | Corrected SHA-256 | Grass / gravel / water error against native at fixed camera | Far radial stock vs corrected |
| --- | --- | --- | --- |
| Fabric 0.16.14 | `1193447b2b96505f2c66896809d64be0c6bb979aa1f909ca25135e1011dd2287` | 0 / 0 / 2.105 | Identical RGB |
| Forge 47.4.28 | `ddad1b0525dea0350c1e1a8001d928ab19dbfddf8eb1f534f3ebeb249e63f6c8` | 0 / 0 / 1.983 | Identical RGB |
| NeoForge 47.1.106 | Same Forge JAR | 0 / 0 / 1.632 | 58 of 921,600 pixels changed by one RGB level |

Each profile copied the same partial 16384×256 world, used 12-chunk render distance, fixed noon and disabled seed preview. The harness laid out adjacent grass, gravel and water strips beneath the reference surface, then sent the vanilla client a forget-chunk packet for (5,0) and dirtied the affected render sections. It held the normal strafe-left key and captured eight positions between X=81.54 and X=91.47. The player faced +Z at pitch 18° and Y=68. All 48 movement samples recorded loaded grass and water chunks, absent target chunk, incomplete streaming window and active Atlas draw. A fixed camera at (87.5,68,-25.5) repeated the view with the surface shader on, temporarily disabled and restored. The table gives mean absolute RGB error, in 0–255 units, against the same run's shader-disabled material crop. On stock those errors were about 89, 54 and 81. All six clients verified zero master volume on disk before launch and live in Minecraft, and saved all dimensions before exit.

The missing region still exposes underground cutaways. In a reviewed 620×80-pixel opening, each corrected client changed all 1,174 native-only sky-colour pixels by at least 16 levels in both shader-on frames. Many pixels already drawn by dark underground geometry stayed visible. On Fabric, 15,872 of 16,669 dark native pixels stayed within two levels of the shader-disabled frame. Native rendering can also briefly retain an old drawable section after its chunk is removed. This bounds the result to loaded-shoreline occlusion and fill over genuinely empty background. The distant-wall seam was outside this fixture.

The local two-JAR stage is `dist/qualification/beta15-mc1201-streaming-depth-ee5a6dd/`. Its `qualification.json` SHA-256 is `183de3136706b20473ea4b56511ed8dceace78019556b291d8fc09d8a23f6c5c`. Each loader's paired directory retains 1280×720 originals, the animated comparison, contact sheet, pixel measurements, live volume and pose logs, and per-profile inputs. `diagnostic-tools/` retains the Java agent, mappings and scripts. The first Fabric probe used the level's broad chunk-presence predicate and stopped before the motion sequence. The completed runs use the client chunk cache's actual returned owner and preserve the interrupted control under `.codex-tmp/native-5e4e421/stream-depth/f-stock01/`.

### December 5 native wall and Atlas rim depth

The Windows comparison used the movement-only JARs from `ee5a6dd143849544047d11253933bef9a5b8999e` and the combined JARs from `c2edde2bb63f3bfef560bbfcf91fcf101ff93d9b`. Both build graphs passed 828 of 828 cases. The only changed archive entry was `assets/ringworld/shaders/core/ring_surface.fsh`. Its LF-normalized SHA-256 `388c98146598da97adff1749ff38c21c5998f4ed0172227ab23506f160a7e6a1` matches the supplied Mac shader.

Each packaged client copied the same Windows 16384×256 save and used the Mac camera coordinates (17.32655,75.15760,−30.73226), pitch 2.7°, 12-chunk view and simulation distances, and a 640×400 framebuffer. The harness first captured the untouched wooded view at yaw 129°. It then cleared a foreground corridor between Y=66 and Y=100 in the disposable save, stopping before the rim. It drove the game camera from yaw 121° through 135° in 0.5° steps and captured eight poses. The centre rays at 125°, 129° and 133° meet the negative-Z inner face at estimated horizontal ranges 160.86, 146.61 and 135.29 blocks respectively. This reproduces the overlap on a different save from the Mac.

At each anchor a diagnostic agent captured the normal composite, suppressed native terrain batches for the Atlas-only reference, then temporarily disabled the surface shader for the native-only reference and restored it. Each counted gain was originally within four RGB levels of Atlas-only. With the new JAR it differed from Atlas-only by at least 20 levels and moved at least 15 levels closer to the native wall in maximum-channel distance. Controls reject moving foliage and changed reference colours. The counts below also require the same gain in the actual turn frame at that yaw. They cover small central wall patches rather than the whole frame.

| Windows runtime | Turn gains at 125° / 129° / 133° | Reverse at anchors | Combined shoreline mean RGB error (grass / gravel / water) |
| --- | ---: | ---: | ---: |
| Fabric 0.16.14 | 8 / 9 / 11 | 0 | 0.000 / 0.000 / 1.587 |
| Forge 47.4.28 | 8 / 9 / 11 | 0 | 0.000 / 0.000 / 1.445 |
| NeoForge 47.1.106 | 8 / 9 / 11 | 0 | 0.000 / 0.000 / 2.828 |

At yaw 133°, framebuffer pixel (320,180) on Fabric changed from the Atlas-only RGB (116,150,231) to (41,41,43). The native-only wall at that pixel was (41,41,41). The exposed blue pinholes in the earlier image receded, while the distance fade remained visible. A recipient can inspect the marked pixel in `f/wall-pixel.png` and all eight pairs in `f/turn.webp`.

With native terrain draws suppressed, the rim was still visible. The 1,216 distinguishable Atlas-only pixels in the yaw-129° wall patch remained identical on all three loaders. At yaw 102°, the far central ray meets the inner face at approximately 444 blocks. On each loader, all 336 selected far-rim pixels with sky in the native-only view matched both the Atlas-only control and the earlier JAR exactly. A vanilla forget-chunk packet also removed the client owner for a wall chunk. The captured patch contained no newly exposed sky after that packet on all three loaders, so the owner check alone cannot establish immediate eviction of the old wall mesh. The paired draw controls establish fallback independently. This test addresses depth priority at the native wall and rim overlap. The earlier underground cutaway at a missing shoreline chunk remains a separate limitation.

The shoreline check repeated the eight-position strafe over loaded grass, gravel and water with a missing client chunk. Each run restored the surface shader after its native-only control and saved normally. All six launches checked the isolated master-volume option before Java startup and again in Minecraft.

The combined Fabric SHA-256 is `8b4a3c70cc470d5f2eef14380c85f896c98afec8941a1e3d394461ce55766b1d`. The combined Forge-family SHA-256 is `c4b669601f7334e5a5fe6140f39ae1b4d6c560dcbc501056038b0c72e2b0050f`. The local `dist/qualification/beta15-mc1201-wall-depth-c2edde2/` stage retains the frozen JARs, original native frames, isolated controls, magnified wall receipt, turn animations, measurements, launch inputs, logs and diagnostic code. Its `qualification.json` SHA-256 is `24f2397b4b050a2710525e814c34e69f092474551593c146b43637207b3c38f0`.

### December 7 Create and Flywheel on Windows

Product commit `010240dcd2b66814550bd397dd5519466d1abb16` adds projection at Flywheel 1.0.5's shared instance draw and indirect culling boundaries. Instance and embedded transforms run before projection. Materials keep their intrinsic positions and normals for lighting. Vanilla programs with ChunkOffset now enable terrain projection during section draws. Both Java 17 test graphs passed 830/830. The local stage is `dist/qualification/beta15-mc1201-create-010240d/`. The Fabric JAR SHA-256 is `4403f12ab1b41904563a0fec9bf4fa52f6584274aa46d243bc648a7205c6a64d`. The Forge-family JAR SHA-256 is `295fa98043a1670674705a3b00f9d67722657793abfec6223278e26ef01981cc`.

Ten muted packaged launches on Windows used copies of the same 2048×128 save. A powered shaft drove an idle mechanical press, and a powered bearing rotated three assembled blocks. All clients saved and exited. At 96 blocks the red payload on accelerated Forge and Fabric moved from framebuffer rows 303–306 on the stock JARs to rows 231–236, aligning with its bearing. Two frames per distance and logged bearing angles confirm motion. An adjacent sea lantern brightened a sampled press pixel from (20,15,13) to (65,49,26) on Fabric and (66,49,26) on Forge.

| Runtime | Native evidence |
| --- | --- |
| Forge 47.4.28, Create 6.0.8, Flywheel 1.0.5 | Indirect and instancing aligned in ordinary and pitched edge views. With Flywheel OFF, restricting projection to native section draws in a stock linked-program control moved the oblique payload from rows 263–269 to 278–285. Restoring stock settings reversed it. The candidate naturally placed it at 278–284. |
| Fabric 0.17.2, Fabric API 0.92.12, Create Fabric 6.0.8.1 build 1744, Flywheel 1.0.5 build 264 | Matched stock and candidate indirect runs and a candidate OFF run verified ordinary alignment. Earlier Fabric Create 0.5.1 uses Flywheel 0.6.11 and is outside this check. |
| NeoForge 47.1.106, Create 6.0.8 | The exact Forge candidate opened the world, rendered the shaft, press and moving structure using the indirect backend, saved and exited. |

The pitched view also exposed a remaining fallback defect. At 96 blocks and pitch −40°, the stationary base was visible but its moving payload was absent with Flywheel OFF on both Forge and Fabric. The corrected accelerated runs showed 44 red payload pixels at rows 556–563. The stage retains 105 original frames, input hashes, motion and live mute readings, render probes, lighting controls and review sheets. Its `qualification.json` SHA-256 is `5c7b5704976ab0ee7df3724426bbbd890ac02f497e83115cb4f340442d28696b`. This stage covers Windows and the listed Create builds.

### December 7 fallback entity visibility at the screen edge

At commit `010240d`, the Create renderer reported a live, ready contraption within render distance at all three camera pitches. At −40°, vanilla rejected its inflated intrinsic box from (125.5,124.5,3.5) to (131.5,127.5,9.5). Toggling only the client entity's noCulling flag restored its moving model in both Forge and Fabric. Restoring the flag made the payload disappear again. This control used identical camera coordinates (32.5,127.62,0.5 eye) and a 960×600 framebuffer.

Product commit `802c2839171083d87e9f0763f06404b610295907` adds a second visibility test at the final vanilla entity-frustum call. A vanilla acceptance still succeeds immediately. Distance, noCulling, renderer readiness and vanilla invalid-box handling run in their original order. After a flat rejection in the active Overworld, the additional test rotates the supplied box about the interpolated entity draw anchor, including the model's render offset and paused frame fraction. It uses the same tangent pose as the entity dispatcher. An extended, off-centre model test checks every transformed corner for two periodic images and an oblique angle. Fabric and Forge each passed 831/831 cases with Java 17. The combined offline build completed Forge; Fabric required an online retry for three uncached dependencies.

| Packaged OFF runtime | Previous / corrected normal red payload pixels at −40° | Corrected normal rows |
| --- | ---: | --- |
| Forge 47.4.28, Create 6.0.8 | 0 / 12 | 557–563 |
| Fabric 0.17.2, Create Fabric 6.0.8.1 build 1744 | 0 / 16 | 557–563 |
| NeoForge 47.1.106, same Forge-family JAR and Create 6.0.8 | corrected smoke / 12 | 557–563 |

With normal culling, the flat box still failed at −40° on each corrected client and the final renderer decision accepted it. At pitch 0° both tests accepted the entity. At −65° both rejected it. The five follow-up clients had isolated saves, confirmed zero master volume and saved all dimensions before normal exit. In the retained comparison, the moving red and green blocks are visible above the bearing only on the corrected side. The earlier stage supplies the accelerated rendering and press-lighting evidence. This follow-up exercised the OFF path on Windows.

`dist/qualification/beta15-mc1201-create-edge-802c283/` retains both JARs, 25 originals, logs, test inputs, diagnostic code and `edge-comparison.png`. Fabric SHA-256 is `f191ae40a5ee7ea8874df39192fafcca1b316795e3dad4f488a02d16e30db332`. Forge-family SHA-256 is `e150474764f5e8e437163a06705477f30641249c5223375d58f59954ad2bd4bc`. The stage's `qualification.json` SHA-256 is `4f20ebcf9eb319d63290a3985822d5c8a9b46ded9f5f868fadee0bdf9c078a6c`. Both archives retain the previous stage's shaders byte for byte.

### December 8 long moving Create structures

Minecraft 1.20.1 product commit `883f446a8967967cff26619feae68f0cecc04ebb` distinguishes Flywheel 1.0.5 entity-owned embeddings from ordinary world visuals. The entity factory supplies the owner and the exact visualization context. A root created in that scope receives the owner. Its descendants inherit the same pivot, including children created later. An independent root created through a retained original context after the factory returns keeps ordinary projection. The pinned Create contraption visual builds its root inside the factory.

Both accelerated backends project the entity pivot once, then rotate the final embedded vertex about it. Indirect culling applies the same rigid motion to the already transformed sphere center and retains its radius with a small rounding margin. Instancing receives a per-embedding uniform. Indirect uses the three padding words which the pinned 112-byte matrix writer clears on every flush. The original model matrix, normal and intrinsic lighting coordinates still reach Flywheel materials. The main Overworld renderer and camera must own the active frame. A different resource-pack matrix layout selects the previous terrain-only projection when its two existing shader sites are available.

In the 2048×128 Windows world, a 16 RPM bearing carried 48 assembled blocks. Colored markers sat at the root and 20 and 40 blocks along the arm, with a fourth marker three blocks off-axis at the end. Each client demonstrated free rotation before the probe held only that entity's drawing angle at 0°, 45° and 90°. The simulation continued. The actual entity origin was (128,180,6). The root marker was half a block farther across X. Using that pivot, the frozen `802c283` Java projection predicted 22.25, 20.49 and 0.01 pixels of upward tip displacement with final-vertex bending. The corresponding measured Forge differences were 22.37, 20.39 and 0.04 pixels. The across-width control puts the arm along Z.

| Forge 47.4.28 at 0° | Tip row | Projected root-to-tip span | Chord angle on screen | Midpoint below chord |
| --- | ---: | ---: | ---: | ---: |
| 802c283 indirect | 308.50 | 263.37 px | −4.66° | 6.11 px |
| 802c283 native OFF | 330.87 | 264.16 px | 0.21° | 0.46 px |
| 883f446 indirect | 330.82 | 264.18 px | 0.20° | 0.60 px |

Fabric Loader 0.17.2 with Create Fabric 6.0.8.1 build 1744 reproduced the phase-0 tip at row 308.50. The corrected indirect image placed it at 330.50 against 330.82 with Flywheel OFF. On Forge and Fabric the corrected indirect paths kept the tip visible near the lower edge at pitch −33° and it left the frame at −36°. At midnight an adjacent lamp brightened the red tip from (33,7,12) to (96,20,20) on Forge and from (33,8,12) to (97,21,21) on Fabric. In the oblique press view the stationary machinery pixel (481,298) changed from (21,20,29) to (63,59,52) on both indirect paths.

The native diagnostic sampled an entity embedding, its deliberately translated and rotated child, and an independent translated and rotated world embedding. Both entity records contained (−0.5,−2.62,58.5) in the three pivot lanes. The Y value encodes a camera-relative delta of −1.62. The independent root had three zero lanes. Temporarily supplying an offscreen renderer context cleared the owner pivot, and restoring the real context restored it. This exercised the buffer writer and frame guard. The original launcher logs and images retain the ordinary on-screen render separately.

Both Java 17 product graphs passed 833/833 cases. Isolated Forge and Fabric clients also joined the Overworld with no Create or Flywheel JARs, verified that the Create class and both Flywheel API and engine classes were absent, saved, and exited. Gradle resolves the two compile-only Flywheel 1.0.5 API artifacts from the [Forge API repository](https://maven.createmod.net/dev/engine-room/flywheel/flywheel-forge-api-1.20.1/1.0.5/) and [Fabric API repository](https://maven.createmod.net/dev/engine-room/flywheel/flywheel-fabric-api-1.20.1/1.0.5/). The Fabric JAR SHA-256 is `f05312e6371c0d320db203be927498f7d68a07e1ae88eb966538c4dba2eac959`. The Forge-family JAR SHA-256 is `8c814e39ec26999c86ecb04847ef8fcf09e42c61bf7948961e7e667dd2ce2afd`.

Forge 47.4.28 also ran the corrected instancing backend. NeoForge 47.1.106 ran the same frozen Forge JAR with Create 6.0.8 on the indirect backend. The phase-0 red tip landed at rows 330.50 and 330.82 respectively. All corrected accelerated runs placed the red tip within half a pixel of the Forge native fallback at each of the three held angles.

The Forge seam control used a bearing at canonical X=8, camera at presentation X=-15.5 (canonical X=2032.5), and a 180-degree arm extending across X=0 to presentation X=-31.5 (canonical X=2016.5). The actual Flywheel render origin changed from (0,0,0) to (-16,371,-53) after a separate elevation excursion and return to the same camera. Its composed model translation changed from (8.99925,180.00024,6.99925) to (25.00075,-190.99825,60.00025). Both indirect runs still encoded the same camera-relative pivot for the root and translated child. The red tip centroid was (680.05,351.85) in native OFF, indirect and rebased indirect at 180 degrees. At 0 degrees all three gave (155.72,298.04). At 90 degrees the three measurements agreed within 0.1 pixel.

The additive local stage is `dist/qualification/beta15-mc1201-create-long-883f446/`. It retains the two runtime JARs, 109 original captures from 13 isolated Windows launches, per-run inputs, logs and measurements, the diagnostic probes, and the two visual comparisons `long-arm.png` and `seam.png`. Every launch verified zero master volume and saved normally. The SHA-256 of `qualification.json` is `e78fcaff7ec33c0738a4ef89786f4a9401440e9b7535e67508eb101878b59149`. Its source is the product commit above. The evidence covers the named Flywheel 1.0.5 distributions on Windows. macOS, the older 0.6 ABI, third-party late independent roots, and graphical offscreen worlds remain outside these native trials.

## Create passenger service on Minecraft 1.20.1 – 12 December 2026

Product commit `f9612bde081bea8cf4166231180547c6f7bc1b26` on `codex/mc1201-1.5-beta`. Windows integrated clients only. The local stage is `dist/qualification/beta15-mc1201-train-f9612bd/`. Nothing published.

Adapted the other backport's track graph, periodic edges, graph sync and ownership checks, routing, targeting and carriage motion to Create 6.0.8. The 1.20.1 client already projects Flywheel visuals in its renderer, so the 1.21.1 visual embedding transforms are not applied a second time. The shared motion and coupling mixins replace the earlier render-only bytecode adapter. Runtime activation is limited to the exact Create builds below. The compilation input is the SHA-256 checked Create Forge JAR. Both Java 17 builds passed 932 tests each, including 94 track and Create cases per build. Neither package bundles Create, Forge or Catnip.

The first Forge course (`rail-g01`) assembled the train but showed an empty bridge and failed on save. This version stores location and curve endpoint fields as X, Y and Z integers. The migration test converts those fields and the version label back to 1.21.1 format to check the original golden digest. After the save repair, `rail-g02` saved successfully but still showed the rider in a different presentation chart. The engine was at 2031.5 and the rider at −15.5. Custom spawns can bypass vanilla's add-entity packet mapping. Registration now selects the local image before insertion into the client section, including the relative movement base. The engine then registered at −16.5 and the rider occupied its actual seat at −23.5. Server coordinates remained canonical at 2031.5 and 2024.5. The first complete timetable passed on `rail-g03`. These earlier runs are retained separately under `.codex-tmp/create-long/`.

### Packaged checks

| Test | Loader | Create | RingWorld SHA-256 |
| --- | --- | --- | --- |
| f04 | Fabric 0.17.2, API 0.92.12 | Fabric 6.0.8.1 build 1744 | `85848d31ae70eb3579634cf72db371e8a1d2f163ae2b55a7de2cf76908c06734` |
| g04-film | Forge 47.4.28 | 6.0.8 | `d1a55eab13d6cfb35f3e9a85c2e0cd6a7be4572466f4acf1251d01289ab01a78` |
| n04 | NeoForge 47.1.106 | 6.0.8 | Same Forge-family JAR |

Each game used a private copy of the same 2048 × 128 world, Creative and zero master volume. The diagnostic waits for 262,144/262,144 Atlas cells, COMPLETE status and renderer readiness. It builds the bridge and course on the copied world, places station blocks, assembles 647 blocks into a locomotive, tender and two coaches, seats the player and gives a double-ended train with two conductors a native Create schedule. Only use the opt-in flags `-Dringworld.createCompatTrainGameplay=true -Dringworld.createCompatTimetable=true` on an isolated disposable copy. The optional `-Dringworld.trainFilm=true` captures the two tracking shots every game tick.

The schedule was East Terminal → West Terminal → Seam Exchange → East Terminal → West Terminal. The intermediate station was passed at speed in both directions while a terminal was the destination, then used as a scheduled stop on the third leg. This checks a physical waypoint along the route. It does not establish support for third-party waypoint instructions or junction dispatch. All eight bogey anchors must cross X=0 in the sequence east, west, east, west. The gold stripe marks X=0. Continuous rider, consist identity, spacing and derailment checks supplement the screenshots. Stopped-save checks independently require one double-ended train, four carriages with two bogeys each, the completed schedule, West Terminal ownership, canonical nodes and reciprocal seam windings.

All three clients recorded the same route, all 32 bogey crossings per client, 43 ticks at every scheduled stop and three through observations at Seam Exchange (one eastbound and two westbound). The saved graph retained both +1 and −1 directed windings. The Forge replay on a separate copy of the stopped world restored the same train UUID `4e2a5a60-c5bf-4ec6-943a-f7363a97dff5` with four carriages at West Terminal, no derailment and a completed schedule. All three profiles were checked for the stop and independent on-disk state. The fresh-process reload was Forge only.

Separate Forge and Fabric launches joined and saved the Overworld with Create, the Flywheel API and the Flywheel engine all absent. The supplemental logs and motion records are in `g04-reopen/`, `g04-bare/` and `f04-bare/`.

The local stage contains `seam-crossings.png`, the marked 20 FPS `RingWorld-1.20.1-train.mp4` (two Forge tracking shots with a labeled station still between), full-resolution reference images, input records and logs. The 814 original PNGs are indexed by `qualification.json` (SHA-256 `906fe781f041015ac571237755a280ad412f16b92240c1614bc2929831ea6407`) and remain in the three disposable run folders. The video combines the first outbound leg with the last inbound leg. It is an edited motion review, not a frame-time benchmark.

Future cross-version changes should compare the 1.20.1 and 1.21.1 implementations together and run matched client courses serially on the shared machine. The 1.21.1 reference course is `train-dec12-film4` (NeoForge, Create 6.0.10). It was not rebuilt in this pass. Separate client/server sessions, other versions of Create, junctions and automatic migration of existing unmarked rail networks are outside this check. Nonempty unmarked networks are rejected before use. Back up existing worlds and use isolated copies for beta testing.

## Factory seam checks, 13 December 2026

Windows 1.20.1. All three muted integrated clients saved and exited. The Java
17 Fabric and Forge graphs passed 41 focused tests each. Retained profiles
are under `.codex-tmp/create-long/`. Reproduce with a disposable copy of the
2048 x 128 Optional Visual Smoke world with a complete Atlas, test master
volume zero, and both `ringworld.createCompatTrainGameplay` and
`ringworld.factorySeam` set to true. This fixture places blocks, changes
the selected slot and saves the world. Never point it at a player save.

| Run | Loader | Create | SHA-256 of RingWorld JAR |
| --- | --- | --- | --- |
| factory-g05 | Forge 47.4.28 | 6.0.8 | `a5de525b1e85de62144f95538c3cdf00aca084a454c37f92e9e757500e2ea74c` |
| factory-n05 | NeoForge 47.1.106 | 6.0.8 | Same Forge JAR |
| factory-f05 | Fabric 0.17.2 | 6.0.8.1 build 1744 | `474deb3ea6471478930b86a28b515ee105ff61d0193d4f8a80c90da9c8831c05` |

On the prior Forge build factory-g01, both seam connectors reported
success while validation rejected both endpoints and the first belt had
a gap. The seam tank formed at width 1 beside a width 2 control. The g02
mapping failure and g04 save mismatch remain separate diagnostic records.

The new adapter keeps endpoint comparisons local and writes only canonical
positions. It projects vertical multiblock bounds into the controller's chart.
On each loader the normal server-side connector use path formed three
five-segment belts, including opposite orders at X 2045 and 1. Both tanks
formed at 2 x 2 x 2. Client controller images were local and serialized back
to canonical X. Two powered belts each moved a stack of three diamonds across
the seam. The three daylight frames were inspected. The 1.21.1 lane tested
actual player clicks. These 1.20.1 tests exercised server-side use directly.

In g04 one stopped inventory recorded position 1.00 after the live item had
passed 3.13. Advancing a stack can leave the controller chunk clean after
an intermediate save. The new hook flags the loaded owner on a crossing.
It neither loads another chunk nor forces a save on every tick. Each final
run forced a full save at about 1.00 before either stack crossed. Independent
region-file inspection of the stopped worlds found all 15 belt and 16 tank
records with canonical owners and three diamonds per belt beyond the crossing
positions of 3 and 2. Final positions were 3.20 on Forge and 3.23 on both
other loaders. This is stopped-file evidence, not a second 1.20.1 launch.

Two Redstone Link transmitters and two receivers used Create's registered
behaviours. Both sides read 7, 12, 7, 0 as opposite transmitters were driven
and turned off. The unscoped distance predicate rejected the same cross-seam
range before and after the network calls. Frequency and strength processing
remain native. Gantry correction passed five coordinate tests per graph.
A moving gantry, remote multiplayer, add-ons and a fresh train circuit were
outside this focused pass.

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

The same 2×2×2 Z-axis vault formed away from the seam but split into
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

Use `-Dringworld.createCompatTrainGameplay=true -Dringworld.reviewWorks=true`
in an isolated, muted Optional Visual Smoke copy. Local receipt roots are
`.codex-tmp/create-long/works05f`, `works05n` and `works05fb`. The two
47.x runs used the identical jar. Both Java 17 builds passed 41 focused
tests each. Each archive differs from the corresponding 04 run only in
the opt-in review class. The 04 runs used natural updates only. The 05
runs all recorded actuator corrections 2041 → -7 and 2050.875 → 2.875.
The largest observed X steps were 0.2511 blocks or less on Forge and
0.265625 on NeoForge and Fabric. Each loader ran with a complete server
Atlas on disk. The server counts for the pumps were 209 mB on 47.x and
17,937 droplets on Fabric. The matching comparisons are within each loader.

- Forge 47.4.28 and NeoForge 47.1.106, Create 6.0.8, SHA-256
  `3318c760e465c2f55392adf68d0d26f1c99cd84dc2f309ec7796d6335557bbfd`.
- Fabric 0.17.2, API 0.92.12, Create 6.0.8.1 build 1744, SHA-256
  `b0b6ae93c61170f9305a648377b7d2b1c2a4eeaf4e12ac40e5c82b3a99802640`.

The earlier `works01f` narrow X-axis vault passed. The pre-fix wide-vault
failure is `works02f`. The isolated reset negative control was performed
on 1.21.1. The 1.20.1 runs establish live corrections on the named
versions and do not establish the old disappearance rate.

## Viaduct relief and sustained transfers, 14 December 2026

Windows integrated, isolated muted clients. Focused Gradle cases passed with zero skips, Fabric 174, Forge 174. Source changes are shared across loaders. The renderer does not check for Create.

### Medium Atlas

The completed 2048 x 128, render distance 5, rail Z 0 world reproduced sharp triangles under the deck. The colour diagnostic identified Atlas fragments. A one-vertex test missed interpolated shoulders, and its correction faded away while the live bridge was still in view. Probe opposite banks within four lattice intervals, wrap only X, and use the higher bank. Across unequal banks require an adjoining near-level ridge and a steep descent on both sides. Retain the correction through the horizontal handoff, then restore the distant silhouette. Tall narrow natural formations can also match. Native blocks, collision, saves and wire data are unchanged.

The first pass (bspike02) still stretched adjacent roofs at different heights into a green sheet. The replacement-face probe separated that case from unlayered ridges. Where a corner would join roofs separated vertically by at least 12 clear blocks, give the tile its own roof, underside and closed edges. The corresponding change in complete mesh vertices was 186,432 to 186,768. This is a geometry count, not a timing benchmark.

- Before bspike01 with the camera fixture, SHA-256 9fd74af55f56c3dd0b775e328ae17bded42c8146d9b28cc345a35f3418eef967
- After bspike03, SHA-256 a10c5ffa3e776597c2dbc10bc32367cada707bf70ad9933a5fcf902807deb3d2
- The final pump build differs from the after archive only in FactoryCrossingReview.class. Production classes and shaders are byte-identical.

Review works-0 through works-3 in .codex-tmp/create-long/<run>/screenshots. Use -Dringworld.createCompatTrainGameplay=true -Dringworld.reviewWorks=true -Dringworld.reviewViaduct=true only in an independent copy of the test rail world. The cameras wait for complete client data. I reviewed the centre, west, east and centre return. The tall spikes are gone in these views. In the east view [125,245) x [400,620), grey pixels (R 64-114, G and B within 3 of R) fell from 23,363 to 2,333. These are colour counts in an affected crop. The very short view still has a coarse terrain silhouette and a small disconnected wall fragment at the upper right, also present in the baseline.

### Create

Use -Dringworld.createCompatTrainGameplay=true -Dringworld.reviewWorks=true -Dringworld.reviewFlow=true with the dedicated disposable factory save. A three-source water intake tests sustained pumping. The first setup leaked beside the final pipe on both the seam and control rigs. Closing just its top and bottom still allowed sideways discharge. The fixture now specifies all six face properties during direct placement and checks all four transverse neighbours. Normal gameplay pipe placement is unchanged.

At ticks 165 and 285 each pair at X 0 matched its control at X 32. The two pumps run in opposite directions. Each motion sequence also crosses X 0 and reverses with real actuator resynchronizations. The seven moving frames and both logistics frames were inspected. Stopped region files show canonical 2 x 2 x 2 vault ownership, all three gems at the correct outputs, matching water in the delivery tanks and only the twelve intake water blocks in the four inspected factory chunk sections.

- Forge 47.4.28 bflow03, flow age=285 initial=[2512, 2512, 2512, 2512] current=[6256, 6256, 6256, 6256]. SHA-256 871e56c5fbe7c3d1498103b4ab18e3ca918aaf80658fee7997368c58e5b6aea0
- NeoForge 47.1.106 bflow03n, flow age=285 initial=[2480, 2480, 2480, 2480] current=[6224, 6224, 6224, 6224]. SHA-256 871e56c5fbe7c3d1498103b4ab18e3ca918aaf80658fee7997368c58e5b6aea0
- Fabric 0.17.2 bflow03f, flow age=285 initial=[198288, 198288, 198288, 198288] current=[501552, 501552, 501552, 501552]. SHA-256 c71df8f43d90dfd358faefc7841c25439adf37dbc7b2bd221650f909a6fb1b28

These runs cover the named integrated clients. Multiplayer, Mac, other view distances and wider add-on combinations remain separate.

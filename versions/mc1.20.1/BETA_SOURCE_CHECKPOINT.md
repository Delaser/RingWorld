# Minecraft 1.20.1 beta source checkpoint

The target is 1.5.0-beta.1 at `9abac63d124b1941bab1117cdc6d0030cd526b5c` with the 1.21.1 Atlas changes at `1d7b23a3e29a051b8edf1336411bf7073ae59ac0`. The build files select Fabric Loader 0.16.14 and Fabric API 0.92.12+1.20.1, and Forge 47.4.28. The same Forge-family JAR requires independent testing on NeoForge 47.1.106.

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

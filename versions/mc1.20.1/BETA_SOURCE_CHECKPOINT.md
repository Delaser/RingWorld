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

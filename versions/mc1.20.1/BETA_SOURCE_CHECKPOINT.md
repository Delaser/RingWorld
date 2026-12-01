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

A compile of 334 source files under `src/main/java` and `src/client/java` returned exit code 1. There are ten diagnostics in production files and 76 in acceptance fixture files. Production diagnostics concern structure frequency/exclusion rules (six), asynchronous chunk writes (two), and interaction reach (two). The file classification is reproducible in the script. Its output directory contains the full javac argument file and diagnostic log. The retained compiler log is `.codex-tmp/mc1201-abi/shared-p632zp2z/javac.log` with SHA-256 `63e2563ca2ede8e10b83c28ecd5a29b021ec6ff8ef94b15a4a1389c50c9ac699`.

The compiler uses `--release 17 -proc:none`. Loader sources, Gradle resource processing, Mixin application, graphics, the DH runtime, and packaged JARs need separate checks. All three native loader runs are pending.

# Minecraft 1.20.1 backport

The active target is [RingWorld 1.6 for Minecraft 1.20.1](QUALIFICATION_1_6.md).
Use Java 17 with Fabric and Forge, with the Forge JAR also checked on early NeoForge. Previous build and release records below retain
their original evidence and scope.

The earlier 1.5.0-beta.1 backport followed 26.x commit `815eed302feeb215adb0ea7913bd57fe6be9d3b7` and targets Java 17 on Fabric, Forge and NeoForge 47.1.106. The isolated build root is `backports/mc1.20.1`. The same Forge-family production JAR has run on both Forge 47.4.28 and NeoForge 47.1.106. See the [Java 17 compiler and Atlas evidence](BETA_SOURCE_CHECKPOINT.md) for the packaged 2048x128 integrated-client results, frame timings and scope.

## Java 17 build

Use Gradle 8.11.1 with the isolated project root and a Java 17 JDK. The official Gradle 8.11.1 binary distribution has SHA-256 `f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6`. The pinned 1.20.1 Iris and Sodium artifacts declare Loom 1.9.2, whose plugin API requires Gradle 8.11 or later.

```sh
gradle -p backports/mc1.20.1 :fabric:build :forge:build
```

The earlier beta passed all 828 cases on Java 17. Forge tests initialize the legacy network event listener lists before the native section-decoder cases. The [beta ledger](BETA_SOURCE_CHECKPOINT.md) records the package identities and native runs.

## Packaged 1.5 beta qualification

Fabric 0.16.14, Forge 47.4.28 and NeoForge 47.1.106 each passed independent first-stop, reopen and final-stop checks at 262,144/262,144 Atlas cells. Each client also passed the two Low-camera readiness checks and displayed 262,144 real Distant Horizons surface samples with flat DH terrain cancelled. The ledger records the noon/rain projections, shader-pack and dripstone runs. Scope is the packaged 2048x128 integrated fixture on this Windows host. On December 4 the unchanged Fabric and Forge clients paced at 60 Hz with VSync enabled. The original NeoForge loading overlay cleared the native swap interval while the option remained enabled. The replacement Forge-family JAR restores that preference when the overlay closes. The [VSync qualification](VSYNC_QUALIFICATION.md) records the display controls, both saved preferences and the independent timing gate.

## Historical 1.4 intake

Status on 15 October 2026: **planned; no build, runtime support or release claimed**.

The target is RingWorld 1.4 functionality from public source
`1533878fe3a6eab7562830b3f39cbd7caae6d46a`, with the existing 1.21.1 backport's
version adaptations and retained correctness fixes. This is a new porting lane.

See the [complete audit and dual-version plan](../../docs/BACKPORT_1_4_DUAL_VERSION_PLAN_2026-10-15.md)
and [acceptance planning contract](../../config/backport-1.4-acceptance-plan.json).

## Intended target

| Item | Decision/status |
| --- | --- |
| Minecraft | Exactly 1.20.1 |
| Game Java / bytecode | Java 17 / class major 61 |
| Loaders | Fabric and Forge 47.x; owner confirmed 15 October 2026 |
| Build JVM, wrapper, Loom, Fabric API, Forge/plugin | Exact reviewed pins pending compiler spike |
| Build root | Proposed isolated `backports/mc1.20.1/`; not created yet |
| Atlas | Format 11, one-block source, bounded snapshots/worker writes |
| Immutable settings / mapping | Format 5 / mapping 4 contract through older serialization adapters |
| Existing newer saves | No downgrade from 1.21.1 or 26.x |
| Compatibility | Vanilla first; optional renderer combinations independently qualified |

NeoForge's own [user guide](https://docs.neoforged.net/user/docs/) recommends
Forge for this Minecraft version. The owner confirmed Fabric/Forge for this
line and Fabric/NeoForge for 1.21.1. Legacy NeoForge is outside the agreed
1.20.1 scope; a Forge result cannot advertise it implicitly.

## Build and testing procedure

1. Pin the official Minecraft client/server, Java runtime, wrapper, mappings,
   loader, APIs, plugin and resolved platform artifacts with hashes. Establish
   Fabric and Forge compile/test/reobfuscated runtime-jar checks. The legacy
   ModDevGradle plugin is a toolchain spike, not an already validated choice.
2. Port shared pure algorithms at Java 17, then older packet codecs, early-login
   ordering, saved data/item NBT, chunk/ticket/lighting internals, mixins, GLSL 150,
   object/sky/cloud rendering and UI through version-owned adapters.
3. Launch each exact jar using its official loader on a dedicated server and a
   real graphics client. Check required handshake/rejection, resource reload,
   canonical topology, partial Atlas and save/disconnect/reopen before advancing.
4. Generate a stopped inventoried **native 1.20.1** production input world;
   never reuse a newer Minecraft save by lowering a data-version tag.
5. For each loader run the complete ten-fixture release suite from the plan:
   creation, worldgen, recovery, Atlas UI/handshake, multiplayer, persisted raids,
   maps/compasses, production lifecycle, curved objects and production render.
   That is 20 core cell-family keys for this line, plus 14 required extension keys.
6. Run the specific 1.4 behavior, performance, crash/fault/recovery, migration/
   rejection, soaked multiplayer and exact packaged-jar checks. Version-specific
   vanilla content can use equivalent test subjects with the same assertion.
7. Freeze/rehash each candidate and retain per-phase immutable evidence,
   screenshots, frametimes, tick/GC/memory metrics and independent disk results.
   Fix defects and repeat affected diagnostics followed by complete replacement
   qualification; no missing or failed key may become accepted by relabelling it.
8. Stage runtime-only MPL-2.0 jars with immutable source links and exact target/
   dependency metadata only after acceptance. Keep platform/renderer claims
   bounded to completed native evidence.

There are no valid 1.20.1 build/run commands yet. Proposed coordinator commands
in the full plan are interfaces to implement. The available planning validator
explicitly reports `PLAN_VALID_NOT_QUALIFIED`; `--require-executable` fails closed.

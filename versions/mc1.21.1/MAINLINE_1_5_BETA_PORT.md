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

## Deferred until the heavy-work window

Resolve the exact 1.21.1 Distant Horizons API coordinate and pins; validate both loader compile graphs; verify Iris/Sodium ABI mappings; then build and test in an isolated cache. Atlas recolouring must preserve saved world state, avoid acquiring chunk tickets, and bound read/decode work. The native two-layer renderer requires 1.21.1-specific shader and buffer validation before it can be enabled.

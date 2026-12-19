# RingWorld 1.6 for Minecraft 1.21.1

The backport goes directly from development on 1.5 to 1.6. No 1.5 backport
release is planned. This is a local preparation plan. Final qualification,
public staging and publication are separate steps.

## Version and package checks

Build from the repository root with the checked-in wrapper. Keep the 0.16.14 baseline separate from profiles requiring the newer loader.

Use Java 21 for the build. The active settings are in
[`gradle.properties`](../../gradle.properties). On the shared Windows host, run the common
launcher from its project folder, one process at a time.

```powershell
python -B Check-RingWorld.py build --target 1.21.1
python -B Check-RingWorld.py scripts --target 1.21.1
```

Expect `ringworld-1.6.0+mc1.21.1.jar` and
`ringworld-neoforge-1.6.0+mc1.21.1.jar`. Verify the loader version field and
`ringworld-build.properties` agree on `1.6.0+mc1.21.1`. The menu label is
`1.6 for Minecraft 1.21.1`. Check the Minecraft dependency, Java class
major 65, MPL-2.0 licence file, loader adapters and absence of bundled
optional mods. Record SHA-256 for each runtime archive.

After the final source revision is fixed, rebuild from that clean revision.
Freeze the four backport JAR hashes before running the five base installations.
Retain first-stop, reopen and final-stop records separately. If a fixture fails,
preserve its world, logs and images. Retry on an independent copy. Reuse a
pass only with identical candidate, dependencies, input save and settings.
A new candidate requires fresh evidence for that archive.

## Runtime profiles

Run the base installations first. Each comma-separated combination below is
a separate profile. These are proposed checks, not supported-mod claims.
Use fresh, private profiles. Verify master volume zero before each launch,
after reset and during the run. Keep all existing worlds and banks untouched.

| Loader | Required input | Profiles |
| --- | --- | --- |
| Fabric Loader 0.16.14 | Fabric API 0.116.15+1.21.1 | Baseline plus upgrade from the retained 1.4 Fabric build and marked prototype |
| Fabric Loader 0.18.4 | Same API | C2ME 0.4.0-alpha.0.30+1.21.1, Sodium 0.6.13 alone, Sodium 0.8.13 alone, Sodium 0.6.13 with Iris 1.8.8 |
| NeoForge 21.1.239 | No optional mods | Baseline, C2ME 0.4.0-alpha.0.124+1.21.1, Create 6.0.10 |
| NeoForge 21.1.251 | Sodium 0.8.13 with Iris 1.8.14-beta.1 | Minimal profile and the reconstructed 57-file profile for issue #250 |
| NeoForge 21.1.265 | No optional mods | Sodium 0.8.13 for #322 and Sable 2.0.6 with bundled Veil 4.3.2 for #302 |

On each base installation, also check Distant Horizons 3.3.3 separately.
For shader runs compare disabled shaders with Complementary Reimagined r5.10
in the same scene. Review tangent, transition and overhead images. Look for
missing terrain, fog differences, opaque clouds and a hidden ring. Verify the
live-to-Atlas transition and Distant Horizons suppression. Record unavailable
or incompatible optional combinations explicitly.

## Gameplay checks after the clean build

1. Open both creation menus and the Atlas settings. Verify default On,
   draft toggles, cancellation and persistence. Capture the compact and
   normal layouts. Start a Small 2,048 by 128 ring. Preserve the active Atlas
   on first stop, compare on reopening and reach 262,144 cells on disk.
   Verify the final live edit, including packed layers. Review the night,
   rain, water, handoff and overhead views. Exercise the 24 to 32 chunk
   distance change during C2ME generation and after completion where applicable.
2. Check both ring rims, natural seam travel, a boat, river clearance,
   generated structures and lighting. Keep a separate seed 297 generation
   case with the river enabled. Confirm the capped portal creation height,
   the existing high-frame lookup and post-return dripstone contact.
   Exercise Create trains through the seam in the listed Create profiles.
3. On each installation run the dedicated save and reopen checks. Keep
   unmarked saves vanilla after enabling the option. Marked saves stay a
   2,048 by 1,024 torus after disabling it. Verify the marker, block edits,
   canonical chunks, no Nether Atlas and unchanged End. Keep the marker
   with the save. Existing missing references are not restored automatically.
4. Use a dedicated test server and two clients for each multiplayer check.
   Compare direct loopback with a controlled extra 100 ms round trip, 50 ms
   per direction. Record actual RTT, movement corrections, peer positions,
   camera continuity and server tick time. Test centre crossing in Creative,
   Spectator and Elytra flight, shared and split Survival portals, the
   80-tick wait, safe exits, cooldown and rejoining in the Nether. Verify
   both return destinations after restarting with the setting reversed.
   Use seed `-2162056627494116761` for the established fortress check at
   chunk (66, 2). For the 114-piece layout verify 208 references, 65
   across Z, and 1,227 block positions against both structure queries.
   Report latency simulation separately from real internet play.

## Scope

Prior 1.5 beta results remain historical. The earlier Large-world stall
limitation remains open. This plan establishes neither performance parity
nor support for arbitrary combinations. Retain the exact source revision,
JAR hashes, dependency hashes, test counts and visual review for sign-off.

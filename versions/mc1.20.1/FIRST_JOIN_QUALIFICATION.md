# Minecraft 1.20.1 first-join qualification

The Windows first-join run uses Java 17 and local source `9911ad25404ccfd8bfd8472cfdbdd8bb19b8102d`. Both build graphs passed 828 of 828 tests. The two frozen runtime JARs, original screenshots, per-profile inputs, logs and pixel comparisons are under `dist/qualification/beta15-mc1201-first-join-9911ad2/` in the dedicated worktree.

| Loader | Version | JAR SHA-256 |
| --- | --- | --- |
| Fabric with Fabric API 0.92.12+1.20.1 | 0.16.14 | `553514d46376bb76434f10c3d752f67063e75b445e8be358dd41a52164d15597` |
| Forge and NeoForge | 47.4.28 and 47.1.106 | `86c488a8fd7ec001851cbae821ee8758ef927638c52bcddaf23cec1494ead33a` |

## Baselines

The original Mac report did not identify a loader, hash or log. The separately frozen Windows comparison JARs are in `dist/qualification/beta15-mc1201-vsync-9ac25d5/`. Fabric is `71cbaa68d2d61612165ee58698ebb8a986025f8e8a80f1d15cd86e8dc1f28d26` from `8eb4db73cd4a37cac1e8dfd7f3804d1829ac96a8`. Forge-family is `387220fae1f63bdbfbe2ddc26d043f5b36517d4b4034ee6428b698bc5192c736` from `9ac25d5c447b41011b7215246e3511e68bc74528`.

* `base-f01` created a default 16384×256 Survival world. The incomplete Atlas HUD was visible. The first-run tutorial toast hid the button. The underlying widget accepted a real pause-menu click at (370,16). A subsequent diagnostic reflection failure interrupted the destination capture. The earlier Atlas fixture directly constructed the destination screen. Its screenshots could not prove a player could find and open it.
* `base-g03` used Forge with only Atlas background generation disabled. The join received geometry, metadata and IDLE status. The incomplete Atlas HUD was absent. The map click worked. Both Forge-family native GUIs override vanilla GUI rendering and dispatch their own post-render event without calling the vanilla method targeted by the old Mixin.
* The `base-g03` radial capture at 20:19:31.654 showed sky. The renderer reported a 1,916,928-vertex reference-height mesh at 20:19:31.900, about eight seconds after the geometry acknowledgement. After re-enabling the surface shader the 20:19:33.111 capture showed the grey strip. This bounds the observed startup gap. The initially labelled "on" frame preceded readiness.
* Some earlier diagnostic attempts ended early. `base-g01` accessed loader classes too early and `base-g02` stopped when silent testing was requested. Each later profile seeds master volume zero before the Java process starts and the probe checks the effective Minecraft volume.
* The acknowledgement previously swallowed a missing Atlas service state and would never replay its metadata. Both ordinary loader load events attach the service synchronously in the successful controls. The corrected path retains the acknowledged connection until the matching Overworld finishes loading, removes it on disconnect or unload, and preserves protocol validation. The pause entry can also open its waiting view once geometry is available.

## Native method

A Java agent external to the runtime JAR clicks the normal menus with the mouse handlers, accepts default Medium Survival and creates a fresh world. All profiles begin without a save or client cache. Manual-generation controls add only `pregenerateTerrainAtlas=false` to the RingWorld configuration. The player never clicks Generate Entire Ring. Naturally visited chunks still populate cells while the generator remains IDLE.

The agent captures the initial HUD, skyward view, pause menu and Generation screen. After those natural captures, the dry-camera control places a glass block below the original X/Z and moves the player to Y=170 with yaw 0 and pitch −90. It verifies camera fluid NONE and waits for the mesh and projection log. It captures the same view with the surface shader enabled, clears the shader briefly in memory, then restores it for a third frame. It also checks the 17 Atlas columns centred on the antipode across all 256 rows. These diagnostics change only the disposable client and save.

## Corrected Windows results

All five clients opened Generation by clicking the top-left pause button at logical (57,28). Each loaded master volume 0.0, used an incomplete client Atlas, hid the HUD with F1, and exited with all dimensions saved. The 591-pixel white glyph mask for the HUD label prefix exactly matched the Fabric baseline in each initial HUD capture and disappeared under F1. The old Forge HUD frame matched zero of those pixels.

| Native profile | Generation | First shader-on vs off | Restored vs off | Stable changed pixels |
| --- | --- | ---: | ---: | ---: |
| Fabric `fix-f03` | Fresh defaults, running | 49,836 | 49,836 | 2,493 |
| Forge `fix-g02-minview` | Fresh defaults, running | 32,059 | 32,059 | 1,623 |
| NeoForge `fix-n01` | Fresh defaults, running | 49,845 | 49,845 | 2,447 |
| Forge `fix-g01` | Idle, ordinary seed preview | 49,886 | 49,886 | 49,886 |
| Fabric `fix-f02-retry-nopreview` | Idle, seed preview disabled for the control | 49,533 | 40,584 | 40,584 |

The counts compare the middle half-height of the native framebuffer. A maximum RGB-component difference of at least 16 counts as changed. Stable pixels changed against the shader-off frame in both comparisons and agreed within 8 between shader-on frames. Normal generation can replace the initial grey reference band with a textured seed preview between captures. The 320×240 logical Forge control used a 960×720 framebuffer. Its pause capture shows the HUD, map button, Mods and Save and Quit to Title with room between them. The other four controls used 1280×720. The temporary vanilla toast can still cover part of the map's Display tab.

All five dry controls observed zero present cells in the 4,352-cell antipodal strip. With both seed preview delivery and Atlas generation disabled, the Fabric client drew a faint haze-coloured band. At x=160..383, y=356..362, the median luma difference from sky was 7.8 on a 0–255 scale for both shader-on frames. Without preview, the generation-fog policy mixes in up to 88% fog colour. On ordinary runs, use the mesh-ready and projection log times when interpreting an early screenshot. The NeoForge default run waited about 7.05 seconds from geometry ACK to first mesh. In the separate `fix-f01-retry` run the untouched Fabric spawn was underwater. The incomplete HUD and the button worked there. The player drowned and the renderer never reported the dry surface draw. That run supplies UI evidence only.

After the Fabric no-preview capture, a diagnostic unloaded the service on the integrated server thread, called the acknowledged player's metadata endpoint, observed exactly one deferred connection, and reattached the service for the same world. The server sent revision 17 once, the client received its world hash and resumed tiles, and status remained IDLE. The client and server both advanced on the same connection. No natural first join in this run exhibited the missing-service order.

The local evidence manifest is `qualification.json`, SHA-256 `5bd0c3434a8cf714e8102c25f060bd79b132ac24e553905a319e4e2f5701f458`. It binds the installed JARs, original screenshot hashes, native logs, launch inputs, observed status and HUD/radial measurements. The external diagnostic agent, its Java source and Python scripts are preserved under `diagnostic-tools/`. Run `review_first.py` and `freeze_first.py` from their working copies in `.codex-tmp/native-5e4e421/first-join/` to repeat the checks. The build used Java 17 and Gradle 8.11.1 with `-p backports/mc1.20.1 :fabric:build :forge:build`. The first offline build lacked three cached dependencies. A normal build succeeded. The shared Gradle smoke profile also seeds master volume zero and verifies it immediately before launch. The two `firstJoinMuteCheck01` preparation tasks independently produced that setting.

The Mac testing chat owns the native Mac comparison. Its reported baseline HUD and mesh-ready log are consistent with the Fabric Windows baseline. These Windows runs establish the two UI fixes, the conditional metadata recovery and the appearance of the dry early surface on this host. Chris's original Mac loader, JAR and logs remain unidentified.

# Java 17 VSync on the packaged 1.20.1 clients

The December 2 noon handoff averaged 96.69 ms on Fabric, 98.73 ms on Forge and 8.46 ms on NeoForge with VSync selected. On Forge, 674 of 726 render-thread samples were in GLFW buffer swap. The [original qualification](BETA_SOURCE_CHECKPOINT.md#final-noon-and-rain-projections-on-all-three-packaged-clients) retains its original JARs and evidence.

## Window placement and effective swap interval

On December 4 the native Windows clients used the same staged JARs and source save. Each loader replayed the same profile at a fixed path from an isolated template, with the same options and a 1280x720 framebuffer. A render-thread Java 17 probe queried the saved option and the driver's `wglGetSwapIntervalEXT` on the current context. A separate observer resolved the native window rectangle to its actual monitor. Windows reported both displays at 1920x1080 and 60 Hz. The primary DISPLAY8 is a virtual output. DISPLAY1 is directly attached to the GTX 1080 Ti.

| Baseline client on DISPLAY8 | Options | Effective interval | Handoff average |
| --- | --- | --- | --- |
| Fabric 0.16.14 | on | 1 | 16.66 ms |
| Forge 47.4.28 | on | 1 | 16.66 ms |
| NeoForge 47.1.106 | on | 0 | 8.51 ms |

After the NeoForge loading overlay, reapplying the enabled setting once restored interval 1. In separate runs, the game window moved from DISPLAY8 to DISPLAY1 for handoff, then returned to DISPLAY8 for radial-up. The same process, window, dimensions, option, camera fixture and 60 Hz output modes were retained. All three clients held interval 1 in the three views and averaged 16.65-16.67 ms with the displays on. The unmodified Fabric and Forge clients paced normally on either screen in this state.

## Legacy loading overlay

A passive call trace on NeoForge shows `DisplayWindow.initRender(1)`, `setupMinecraftWindow(0)`, then Minecraft calling `Window.updateVsync(true)`. After this, `DisplayWindow.render` issued 257 more `glfwSwapInterval(0)` calls during the startup overlay in the traced control. The older NeoForge earlydisplay 47.2.2 contains that render-time override. The Forge 47.4.28 earlydisplay binary lacks the override in its render method.

At `9ac25d5`, the shared Forge-family client adapter reapplies the stored preference exactly when `ForgeLoadingOverlay.render` closes the early display. Both target loaders contain that handoff. The exact Forge-family candidate SHA-256 is `387220fae1f63bdbfbe2ddc26d043f5b36517d4b4034ee6428b698bc5192c736`. Its three changed archive entries are the client Mixin, its config and the refmap. Fabric remains byte-identical at `71cbaa68d2d61612165ee58698ebb8a986025f8e8a80f1d15cd86e8dc1f28d26`. Both modules completed their full 828-case Java 17 builds. Source and artifacts remain local.

## What reproduced on this host

Both corrected Forge-family launches retained interval 1 from startup through all three captured stages. The enabled NeoForge and Forge handoff averages were 16.66 ms. Independent saved-off launches retained interval 0 through all stages on the identical JAR. Those handoffs averaged 8.47 ms on both loaders with a 120-frame cap. The loading-overlay fix respects the user's saved option.

The December 2 Fabric/Forge slowdown did not reproduce. A read-only Windows notification window received `GUID_SESSION_DISPLAY_STATUS` value 1 (display on). The AC idle setting was 900 seconds. After more than 900 seconds without input, both session and console still reported on. Between game runs `CallNtPowerInformation(SystemExecutionState)` returned `0x3`, including a display-required request. The test did not issue a power request, turn a display off, or change system settings. Display inactivity during the historical tests remains an unverified hypothesis. The interval-zero NeoForge result explains the misleading earlier comparison, while the reason for the earlier Fabric/Forge swap delay remains open. [Windows power-setting notifications](https://learn.microsoft.com/en-us/windows/win32/power/power-setting-guids)

## Independent packaged results

| Candidate on DISPLAY8 | Tangent / handoff / radial-up average (ms) | Intervals over 50 ms by view |
| --- | --- | --- |
| Fabric | 16.664 / 16.661 / 16.661 | 2 / 0 / 0 |
| Forge 47.4.28 | 16.687 / 16.663 / 16.658 | 1 / 0 / 0 |
| NeoForge 47.1.106 | 16.706 / 16.663 / 16.663 | 2 / 0 / 0 |

All nine stages passed the independent agent and verifier below. All 18 in-stage observations reported the saved option on, interval 1, an active window and the same 60 Hz output. Each process captured its three images, saved the integrated world and exited normally. The replacement candidate and exact Fabric control are staged separately under `dist/qualification/beta15-mc1201-vsync-9ac25d5/`. The December 2 staged pair and its qualification receipt remain at their original paths. The unaffected saved-world and DH results retain their original artifact provenance.

The unchanged older NeoForge JAR completed a separate final run with the new witness attached. The verifier rejected it at tangent because the saved option was true and the native interval was zero. In a separate in-memory negative control, replacing only the positive Forge timing rows with the archived December 2 measurements triggered the timing gate. The original files were preserved. The new `qualification.json` SHA-256 is `eaa59cc51b2388b5453deefd03e83dcc9de30eee24cd88a6a44b274a0538ac74`. It includes the profile paths, candidate and screenshot hashes, native samples, and the rejection reasons.

## Repeating the synchronized timing gate

Use a fresh disposable 1.20.1 projection profile and the exact installed JAR under test. The gate is independent of the mod and requires Windows with WGL_EXT_swap_control. Keep the game window active and entirely inside one monitor during each camera stage. Choose a frame cap at least as high as the monitor refresh rate. Build the read-only witness with JDK 17 from the repository root, for example in PowerShell.

```powershell
$probe = Join-Path $env:TEMP ("ringworld-vsync-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path $probe | Out-Null
javac --release 17 -d $probe versions/mc1.20.1/vsync/ProjectionVsyncWitness.java
jar --create --file "$probe/witness.jar" --manifest versions/mc1.20.1/vsync/MANIFEST.MF -C $probe ProjectionVsyncWitness.class
```

Add the single JVM argument `-javaagent:<absolute-path-to-witness.jar>` to the prepared packaged projection launch. The Java working directory must be the fresh game profile, or supply `-javaagent:<jar>=<absolute-path-to-logs/latest.log>`. Use the usual noon fixture through all three screenshots and normal exit. The witness reads the selected option and the native swap interval on the render thread twice during each stage. It identifies the containing monitor from the game window rectangle and records that monitor's active refresh rate. The native measurements and existing frame metrics are in the same game log.

```powershell
python scripts/verify_mc1201_vsync.py <profile>/logs/latest.log
```

A positive verdict requires all three completed stages in order, two active matching measurements in each, the option enabled, native interval 1, and at least eight seconds of measured frames per stage. For this single-refresh test the mean frame interval must be within 15% of the monitor period, with at most 1% of measured intervals over 50 ms (one is allowed for small samples). For a separate saved-off control use `--off-control`. It requires the option disabled and interval zero and emits its own control verdict. Earlier logs lacking native measurements cannot qualify synchronized pacing. Run `python -m unittest scripts.test_verify_mc1201_vsync` for the verifier regression cases.

# Terrain frame checks

Run these checks against the PNGs from a single muted client in a copied test world. Keep the ordinary server, collision, save, camera and tracking checks. Loaded chunks alone cannot prove that the player saw their contents.

Use Python 3.11 or newer with Pillow. Run `python scripts/test_check_terrain_frames.py` for the six offline tests. Use a distinct receipt for every client and attempt.

## Nether arrival

Use the seed −83511895 portal fixture at render distance 16 with a 2,048 × 128 ring. Record the settled views at ticks 105 and 165 and the view after turning around. Initial load overlays can be legitimate. The test never reads the vanilla section count as a proxy for Sodium.

```powershell
python scripts/check_terrain_frames.py portal --game 26.3 --loader fabric --jar $product --renderer $sodium --frames screenshots/late105.png screenshots/late165.png screenshots/reverse.png --receipt portal-review.json
```

For the stock renderer use `--vanilla` in place of `--renderer $sodium`. A portal edge on an empty field can have contrast. In the central three quarters of both axes we require at least 1,800 edges spread over 48 of 144 tiles. The reference set includes the dark walls, a portal reversal and the old missing-terrain failure.

## Coordinate rebase

Use the 24-chunk Overworld hillside control with a stationary camera. Read back the last pre-shift frame and the **first** presented frames after the forced shift and automatic reset. The pre-swap probe must write one `BP PRESENT <phase> <frame> draws=<n> visible=<n>` measurement for each of 1/5, 2/1 and 3/1. Supply the actual mod files installed for that run.

```powershell
python scripts/check_terrain_frames.py rebase --game 1.20.1 --loader forge --jar $product --renderer $embeddium --frames bp-present-1-5.png bp-present-2-1.png bp-present-3-1.png --present-log console.log --receipt hillside-review.json
```

Compare local contrast, its spatial coverage and visible section counts with the pre-shift frame. A loss above 25% in any one fails. The section check catches the partial rebuild that kept the near hillside but lost the rest. The image check catches a blank output even if the counts stay high.

## Recovery

Exit zero indicates a pass. Review failures with the original PNGs and logs. A missing file, changing window size or ambiguous log is invalid evidence. Repeat just the affected fixture with its fixed camera pose. Reusing the same command after an interruption reuses a passing measurement only if every input hash, the checker, the Pillow version and the supplied game and loader match. Always check the current exit status. A receipt retained after a command error describes the earlier run only.

These thresholds were calibrated on the two named shots. They do not grade arbitrary skies, dark caves or moving camera paths. The checker records digests of the supplied files. The launcher remains responsible for confirming installed JARs and the timing of the readback.

# Terrain frame checks

Run these checks against the PNGs from a single muted client in a copied test world. Keep the ordinary server, collision, save, camera and tracking checks. Loaded chunks alone cannot prove that the player saw their contents.

Use Python 3.11 or newer with Pillow. Run `python scripts/test_check_terrain_frames.py` and `python scripts/test_check_camera_frames.py` for the offline tests. From the repository root, `python -m unittest scripts.test_check_camera_frames scripts.test_check_terrain_frames` runs both suites together. Use a distinct receipt for every client and attempt.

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

## Moving conductor

For the [two-client camera check](REMOTE_CAMERA_98.md), capture the completed main target at the return from `GameRenderer.render()V`. A level render pass can finish before Iris composites terrain into this target. Keep the earlier image for comparison. A completed frame with little detail fails even if the earlier pass has plenty of detail.

The 26.4 Fabric fixture uses a 960 × 540 window, an eight-chunk view and the operator on a stone platform at (1027.5, 99, 16.5). The train crosses X zero on a 2,048 × 128 ring. Record frames 1, 2, 5, 12, 24 and 48 as the camera moves to the conductor and again on return.

```powershell
python scripts/check_camera_frames.py $session --receipt camera-review.json
```

The moving-platform launcher calls `check_camera_frames.verify(session)` after checking the stopped world, tracking and edits. Require `passed` to be true. The same check can run offline against the session directory. Keep the receipt outside the session and use a new name each time. The verifier reads the following evidence.

- `result.json` and the operator’s `A/installed.json`, `A/receipt.json`, options, installed mods and console log. For Iris, the installed Complementary Reimagined r5.10 pack must match the launch hash and appear in the log.
- `review.json` with the operator log and screenshot hashes. Older `floor.json` captures support a narrower comparison using the level-pass camera and the completed image callbacks.
- Paired images in `A/screenshots`. For example, `A0cold1.png` is the diagnostic image and `A0presentedcold1.png` is the completed image. The body sequence uses `return` in place of `cold`. Each completed image needs a unique `presented Saved screenshot as` callback.
- The level-pass `COLD FRAME` records in order, and a `V31 PRESENT` camera and subject position at render return for every current sample. Check the first rendered pose independently of the preceding tick. For Ultra, wait for a complete window and an active voxel upload before possession. The readback records whether each later view is still settling.

Downsampling the centre to 96 × 48 reduces scan-line contrast. The first remote frame needs 180 horizontal changes across nine tiles. Later remote frames need 260 across 18 tiles. The return towards the wall needs 750 across 40 tiles. These limits test distributed detail for this camera route. They cannot certify smooth motion, lighting accuracy or complete terrain. Inspect the images and keep the movement results separately.

## Recovery

Exit zero indicates a pass. Review failures with the original PNGs and logs. A missing file, changing window size or ambiguous log is invalid evidence. Repeat just the affected fixture with its fixed camera pose. The portal and rebase checks reuse a passing measurement only if every input hash, the checker, the Pillow version and the supplied game and loader match. Always check the current exit status. A receipt retained after a command error describes the earlier run only.

The thresholds are specific to the named fixtures. They do not grade arbitrary skies, dark caves or other camera paths. The checker records digests of the supplied files. The launcher remains responsible for confirming installed JARs and the timing of the readback.

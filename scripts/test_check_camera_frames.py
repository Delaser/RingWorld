import io
import json
from pathlib import Path
import tempfile
import unittest

try:
    from PIL import Image
except ImportError:
    Image = None

if Image is not None:
    if __package__:
        from . import check_camera_frames as checker
    else:
        import check_camera_frames as checker


@unittest.skipIf(Image is None, "optional screenshot tests need Pillow")
class CameraFramesTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.folder = Path(temp.name)
        self.owner = self.folder / "A"
        self.shots = self.owner / "screenshots"
        self.shots.mkdir(parents=True)
        for sub in ("mods", "shaderpacks"):
            (self.owner / sub).mkdir()
        (self.owner / "options.txt").write_text("soundCategory_master:0.0\nrenderDistance:8\n")
        self.mods = {}
        for file in ("ringworld-example.jar", "probe.jar", "iris-example.jar", "sodium-example.jar"):
            jar = self.owner / "mods" / file
            jar.write_text(file)
            self.mods[file] = checker.digest(jar)
        self.pack = self.owner / "shaderpacks" / checker.PACK
        self.pack.write_bytes(b"pack")
        self.install = dict(candidate=dict(game="26.4", loader="fabric", head="revision",
                                           sha256=self.mods["ringworld-example.jar"]),
                            muted=True, mods=self.mods, pack=checker.digest(self.pack), role="A")
        rows = ["Loading Minecraft 26.4 with Fabric Loader 0.20.1", f"Using shaderpack: {checker.PACK}",
                "Hybrid active center=1024", "V31 SETTLED ULTRA",
                "COLD SESSION 1 tick=101"]
        # A checkerboard survives the low-pass filter. The early target has only scan lines.
        texture = Image.new("L", (96, 48))
        texture.putdata([255 * ((i + i // 96) % 2) for i in range(96 * 48)])
        self.pattern = io.BytesIO()
        texture.resize((960, 540), Image.Resampling.NEAREST).save(self.pattern, "PNG")
        stripes = Image.new("L", (1, 540))
        stripes.putdata([255 * (y % 2) for y in range(540)])
        self.empty = io.BytesIO()
        stripes.resize((960, 540), Image.Resampling.NEAREST).save(self.empty, "PNG")
        for tick, (phase, n) in enumerate(checker.FRAMES, start=101):
            body, x, z = ("true", 1027.5, 16.5) if phase == "return" else ("false", 2030.5, 9.5)
            key = phase + str(n)
            name = f"A0presented{key}.png"
            (self.shots / name).write_bytes(self.pattern.getvalue())
            (self.shots / f"A0{key}.png").write_bytes(self.empty.getvalue())
            rows += [f"COLD FRAME {n} tick={tick} body={body} gap=12 x={x} z={z} eye={x} ground=sample",
                     f"V31 PRESENT {key} body={body} camera=({x}, 176.0, {z}) subject=({x}, 175.0, {z}) "
                     "ready=true quality=ULTRA", f"presented Saved screenshot as {name}"]
        self.log = "\n".join(rows)
        self.record()

    def record(self):
        log = self.owner / "console.log"
        log.write_text(self.log)
        sha = checker.digest(log)
        shots = {p.name: checker.digest(p) for p in self.shots.glob("*.png")}
        (self.folder / "result.json").write_text(json.dumps(dict(exit=0, A=sha)))
        (self.folder / "review.json").write_text(json.dumps(dict(roles=dict(A=dict(shots=shots, log=sha, sha=sha)))))
        (self.owner / "installed.json").write_text(json.dumps(self.install))
        (self.owner / "receipt.json").write_text(json.dumps(
            dict(exit=0, master=0, logs=sha, mods=self.mods, screens=list(shots))))

    def test_only_completed_target_counts(self):
        result = checker.verify(self.folder)
        self.assertTrue(result["passed"])
        self.assertEqual(len(result["frames"]), 12)
        self.assertFalse(any(row["intermediate"]["visible"] for row in result["frames"].values()))

    def test_detailed_intermediate_cannot_cover_blank_first_return(self):
        (self.shots / "A0return1.png").write_bytes(self.pattern.getvalue())
        (self.shots / "A0presentedreturn1.png").write_bytes(self.empty.getvalue())
        self.record()
        result = checker.verify(self.folder)
        self.assertFalse(result["passed"])
        self.assertIn("return1", result["failures"][0])

    def test_missing_and_duplicate_callbacks_fail(self):
        original = self.log
        for line in ("", "presented Saved screenshot as A0presentedcold2.png"):
            self.log = original.rsplit("\n", 1)[0] + "\n" + line
            self.record()
            with self.assertRaisesRegex(ValueError, "ambiguous"):
                checker.verify(self.folder)

    def test_stale_camera_is_rejected_even_with_detail(self):
        self.log = self.log.replace("2030.5", "1027.5")
        self.record()
        result = checker.verify(self.folder)
        self.assertFalse(result["passed"])
        self.assertIn("wrong camera", result["failures"][0])

    def test_camera_cannot_change_between_level_and_final(self):
        self.log = self.log.replace("camera=(2030.5", "camera=(1027.5", 1)
        self.record()
        with self.assertRaisesRegex(ValueError, "before presenting"):
            checker.verify(self.folder)

    def test_ultra_selection_without_a_complete_window_is_insufficient(self):
        self.log = self.log.replace("Hybrid active center=1024", "waiting")
        self.record()
        with self.assertRaisesRegex(ValueError, "complete Ultra"):
            checker.verify(self.folder)

    def test_changed_shot_and_changed_install_are_invalid(self):
        image = self.shots / "A0presentedcold2.png"
        image.write_bytes(self.empty.getvalue())
        with self.assertRaisesRegex(ValueError, "changed screenshot"):
            checker.verify(self.folder)
        image.write_bytes(self.pattern.getvalue())
        (self.owner / "mods/probe.jar").write_bytes(b"other")
        with self.assertRaisesRegex(ValueError, "installation"):
            checker.verify(self.folder)

    def test_inactive_or_replaced_shader_pack_is_not_evidence(self):
        original = self.log
        self.log = self.log.replace("Using shaderpack:", "Disabled shaderpack:")
        self.record()
        with self.assertRaisesRegex(ValueError, "shader pack"):
            checker.verify(self.folder)
        self.log = original
        self.record()
        self.pack.write_bytes(b"other")
        with self.assertRaisesRegex(ValueError, "shader pack"):
            checker.verify(self.folder)

    def test_log_and_mute_must_still_match(self):
        log = self.owner / "console.log"
        log.write_text(self.log + "\nextra")
        with self.assertRaisesRegex(ValueError, "log changed"):
            checker.verify(self.folder)
        log.write_text(self.log)
        (self.owner / "options.txt").write_text("soundCategory_master:1.0\nrenderDistance:8\n")
        with self.assertRaisesRegex(ValueError, "client settings"):
            checker.verify(self.folder)

    def test_historical_probe_requires_its_own_screenshot_manifest(self):
        self.log = "\n".join(line for line in self.log.splitlines() if not line.startswith("V31 "))
        self.record()
        with self.assertRaisesRegex(ValueError, "final camera pose"):
            checker.verify(self.folder)
        (self.folder / "review.json").rename(self.folder / "floor.json")
        self.assertTrue(checker.verify(self.folder)["passed"])


if __name__ == "__main__":
    unittest.main()

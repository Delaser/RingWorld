from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

try:
    from PIL import Image
except ImportError:
    Image = None

if Image is not None:
    if __package__:
        from . import check_terrain_frames as checker
    else:
        import check_terrain_frames as checker


@unittest.skipIf(Image is None, "optional screenshot tests need Pillow")
class TerrainFramesTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        root = Path(tmp.name)
        self.receipt = root / "proof.json"
        self.jar = root / "product.jar"
        self.jar.write_bytes(b"product")
        self.renderer = root / "renderer.jar"
        self.renderer.write_bytes(b"renderer")
        self.frames = [root / f"{n}.png" for n in range(3)]
        for n, frame in enumerate(self.frames):
            Image.effect_noise((480, 270), 45 + n).save(frame)
        self.log = root / "present.log"
        self.log.write_text("BP PRESENT 1 5 draws=5 visible=1200\n"
                            "BP PRESENT 2 1 draws=5 visible=1180\n"
                            "BP PRESENT 3 1 draws=5 visible=1210\n")

    def check(self, case="portal"):
        return checker.check(case, "26.3", "fabric", self.jar, self.renderer,
                             self.frames, self.receipt, self.log if case == "rebase" else None)

    def test_return_frame_cannot_hide_a_blank_first_frame(self):
        self.assertTrue(self.check("rebase")["passed"])
        Image.new("RGB", (480, 270), "black").save(self.frames[1])
        self.assertFalse(self.check("rebase")["passed"])

    def test_nearby_detail_cannot_hide_missing_sections(self):
        self.assertTrue(self.check("rebase")["passed"])
        self.log.write_text(self.log.read_text().replace("1180", "90"))
        self.assertFalse(self.check("rebase")["passed"])

    def test_repeat_and_missing_telemetry_are_invalid(self):
        for log in ("", self.log.read_text() * 2):
            self.log.write_text(log)
            with self.assertRaises(ValueError):
                self.check("rebase")

    def test_portal_rim_on_empty_sky_is_insufficient(self):
        sky = Image.new("RGB", (480, 270), "red")
        sky.paste("black", (100, 44, 104, 210))
        sky.save(self.frames[2])
        self.assertFalse(self.check()["passed"])

    def test_only_unchanged_passing_evidence_reuses_measurement(self):
        self.assertTrue(self.check()["passed"])
        with patch.object(checker, "measure", wraps=checker.measure) as measure:
            self.check()
            measure.assert_not_called()
            self.renderer.write_bytes(b"new")
            self.check()
            self.assertEqual(measure.call_count, 3)
            self.jar.write_bytes(b"new")
            self.check()
            self.assertEqual(measure.call_count, 6)
            self.receipt.write_text("truncated")
            self.assertTrue(self.check()["passed"])
            self.assertEqual(measure.call_count, 9)

    def test_duplicate_inputs_and_corrupt_screenshot_fail(self):
        self.frames[1].write_bytes(b"bad")
        with self.assertRaises(OSError):
            self.check()
        self.frames[1] = self.frames[0]
        with self.assertRaises(ValueError):
            self.check()


if __name__ == "__main__":
    unittest.main()

import unittest

from scripts.verify_mc1201_vsync import STAGES, verify


def projection(average=16.67, interval=1, option=True, slow=0):
    maximum = max(average + 0.5, 51.0 if slow else 0.0)
    lines = []
    for stage in STAGES:
        lines.append(f"[projection-capture] {stage} capture armed")
        for sample in (1, 2):
            lines.append(f"[vsync-witness] {stage} sample={sample} option={str(option).lower()} "
                         f"interval={interval} active=true display=DISPLAY8 hz=60 xy=320,180 size=1280x720")
        lines.append(f"[projection-capture] {stage} frame metrics: samples=1183, average={average} ms, "
                     f"max={maximum} ms, over50ms={slow}")
    return "\n".join([*lines, "[projection-capture] result=true, captures complete"])


class VsyncGateTest(unittest.TestCase):
    def test_synchronized_and_disabled_results_are_distinct(self):
        self.assertEqual("VSYNC_ON_VERIFIED", verify(projection())["status"])
        off = projection(8.44, 0, False)
        self.assertEqual("VSYNC_OFF_CONTROL", verify(off, expected_on=False)["status"])
        with self.assertRaises(ValueError):
            verify(off)

    def test_historical_slow_and_unsynchronized_timings_fail(self):
        for average, interval in ((98.7329, 1), (8.4595, 0), (8.4595, 1), (16.67, 0)):
            with self.subTest(average=average, interval=interval), self.assertRaises(ValueError):
                verify(projection(average, interval, slow=38 if average > 50 else 0))

    def test_native_samples_are_required_inside_each_stage(self):
        log = projection().replace("[vsync-witness] handoff sample=2", "[other] handoff sample=2")
        with self.assertRaises(ValueError):
            verify(log)

    def test_slow_intervals_and_changed_monitor_fail(self):
        with self.assertRaises(ValueError):
            verify(projection(slow=25))
        with self.assertRaises(ValueError):
            verify(projection().replace("display=DISPLAY8", "display=DISPLAY1", 1))

#!/usr/bin/env python3
"""Static contracts for frozen production lifecycle qualification."""

from __future__ import annotations

import gzip
from pathlib import Path
import struct
import sys
import tempfile
from types import SimpleNamespace
import unittest

ROOT = Path(__file__).resolve().parents[1]
SCRIPTS = ROOT / "scripts"
if str(SCRIPTS) not in sys.path:
    sys.path.insert(0, str(SCRIPTS))

from qualification_test_paths import directory_link
from run_gradle_production_lifecycle_qualification import (  # noqa: E402
    ATLAS_MAGIC, ATLAS_VERSION, GradleProductionLifecycleError,
    DESTINATION, _atlas_observation, _retain_failed_world, _source_world, _tasks, _validate_source_version, _world_inventory,
)


class GradleProductionLifecycleQualificationTest(unittest.TestCase):
    def test_death_fails_before_atlas_timeout_without_respawn(self) -> None:
        source = (ROOT / "src/client/java/dev/ringworld/client/ProductionLifecycleTestClient.java").read_text(encoding="utf-8")
        start = source.index("if (RingMinecraftClientAccess.screen(client) instanceof DeathScreen")
        end = source.index("if (!client.isGameLoadFinished()", start)
        guard = source[start:end]
        self.assertIn("!client.player.isAlive()", guard)
        self.assertIn('finish(client, false, "player died stage="', guard)
        self.assertIn("return true;", guard)
        self.assertLess(start, source.index("if (++stageTicks > timeoutTicks)"))
        self.assertNotIn("respawn", source.lower())

    def test_task_inventory_is_loader_symmetric(self) -> None:
        fabric, neoforge = _tasks("fabric"), _tasks("neoforge")
        self.assertEqual(set(fabric), set(neoforge))
        self.assertEqual(":runProductionLifecycleClient", fabric["run"])
        self.assertEqual(":neoforge:runProductionLifecycleClient", neoforge["run"])
        with self.assertRaises(GradleProductionLifecycleError):
            _tasks("forge")

    def test_atlas_observation_requires_complete_matching_geometry(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "atlas.rwat.gz"
            width, circumference, step = 16, 32, 8
            columns, rows = circumference // step, width // step
            header = struct.pack(">IIQIIIIIQ", ATLAS_MAGIC, ATLAS_VERSION, 7,
                                 width, circumference, step, columns, rows, 3)
            # Format 10 stores full water coverage and light level three in
            # the same byte; the high nibble is valid data, not invalid light.
            cell = b"\x01" + struct.pack(">hIBI", 64, 0x336699, 0xF3, 0x334455)
            path.write_bytes(gzip.compress(header + cell * (columns * rows)))
            observation = _atlas_observation(path, width, circumference)
            self.assertEqual(columns * rows, observation["present_cells"])
            broken = bytearray(gzip.decompress(path.read_bytes()))
            broken[len(header)] = 0
            path.write_bytes(gzip.compress(bytes(broken)))
            with self.assertRaisesRegex(GradleProductionLifecycleError, "complete"):
                _atlas_observation(path, width, circumference)

    def test_failed_world_survives_run_cleanup_without_overwriting_evidence(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory).resolve()
            paths = SimpleNamespace(run_directory=root / "run", world_directory=root / "world")
            paths.world_directory.mkdir()
            stopped = paths.run_directory / "run-production-lifecycle" / "saves" / DESTINATION
            stopped.mkdir(parents=True)
            (stopped / "level.dat").write_bytes(b"first stopped save")
            retained = _retain_failed_world(paths, stopped)
            self.assertFalse(stopped.exists())
            self.assertEqual(paths.world_directory, retained.parent)
            stopped.mkdir()
            with self.assertRaisesRegex(GradleProductionLifecycleError, "retain"):
                _retain_failed_world(paths, stopped)
            self.assertEqual(b"first stopped save", (retained / "level.dat").read_bytes())

    def test_world_inventory_is_content_bound_and_rejects_symlinks(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "level.dat").write_bytes(b"first")
            first = _world_inventory(root)
            (root / "level.dat").write_bytes(b"second")
            second = _world_inventory(root)
            self.assertNotEqual(first["sha256"], second["sha256"])
            target = root / "target"
            target.mkdir()
            (target / "chunk").write_bytes(b"target")
            link = root / "link"
            directory_link(link, target)
            with self.assertRaisesRegex(GradleProductionLifecycleError, "non-symlink"):
                _source_world(str(link))
            with self.assertRaisesRegex(GradleProductionLifecycleError, "symlink"):
                _world_inventory(root)

    def test_source_version_allows_only_forward_patch_use(self) -> None:
        _validate_source_version("26.1", "26.1")
        _validate_source_version("26.1", "26.1.2")
        _validate_source_version("26.1.2", "26.2")
        _validate_source_version("26.2", "27.4")
        with self.assertRaisesRegex(GradleProductionLifecycleError, "outside"):
            _validate_source_version("26.2-snapshot-1", "26.2")
        with self.assertRaisesRegex(GradleProductionLifecycleError, "older target"):
            _validate_source_version("26.1.2", "26.1")
        with self.assertRaisesRegex(GradleProductionLifecycleError, "outside"):
            _validate_source_version("26.0", "26.1")

    def test_gradle_profiles_use_frozen_source_sets(self) -> None:
        fabric = (ROOT / "build.gradle").read_text(encoding="utf-8")
        neoforge = (ROOT / "neoforge/build.gradle").read_text(encoding="utf-8")
        fabric_profile = fabric[fabric.index("productionLifecycleClient {"):
                                fabric.index("curvedObjectCaptureClient {")]
        neo_profile = neoforge[neoforge.index("productionLifecycleClient {"):
                              neoforge.index("strongholdTestServer {")]
        self.assertIn("qualificationFrozenRuntimeSourceSet", fabric_profile)
        self.assertIn("qualificationFrozenRuntimeSourceSet", neo_profile)
        self.assertIn("headlessPrewarmServer", fabric)
        self.assertIn("headlessPrewarmServer", neoforge)


if __name__ == "__main__":
    unittest.main()

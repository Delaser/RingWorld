#!/usr/bin/env python3
"""Pure tests for the pinned Gradle Atlas UI runner."""

from __future__ import annotations

import json
from pathlib import Path
import shutil
import tempfile
import unittest

from minecraft_qualification_executor import ExecutedCommand
from minecraft_qualification_model import QualificationPaths, Verdict
from run_gradle_atlas_ui_qualification import (  # noqa: E402
    CAPTURE_NAMES, HANDSHAKE_MARKERS, PASS_MARKER, ROOT, _command, run,
)
from run_minecraft_qualification import SourceProvenance, load_manifest


RUN_ID = "20260813T120000Z-abcdef123456"


class GradleAtlasUiQualificationTest(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        (self.root / "config").mkdir()
        shutil.copy2(ROOT / "config/minecraft-version-matrix.json", self.root / "config/minecraft-version-matrix.json")
        (self.root / "gradlew").write_text("#!/bin/sh\n", encoding="utf-8")
        self.provenance = SourceProvenance(
            "a" * 40, "main", "a" * 40, "https://github.com/Delaser/RingWorld.git",
            "b" * 64, "c" * 64, 'openjdk version "25"',
        )

    def tearDown(self) -> None:
        self.temp.cleanup()

    def executor(self, command, paths, *, ordinal):
        self.assertEqual(ordinal, 1)
        self.assertIn("-Pminecraft_version=26.1", command.argv)
        self.assertEqual(command.argv[-1], ":runAtlasUiClient")
        cache_index = command.argv.index("--project-cache-dir") + 1
        self.assertEqual(Path(command.argv[cache_index]), paths.cache_directory / "gradle-project")
        run_root = paths.run_directory / "run-atlas-ui"
        (run_root / "logs").mkdir(parents=True)
        (run_root / "screenshots").mkdir()
        world = run_root / "saves" / "Atlas UI" / "level.dat"
        world.parent.mkdir(parents=True)
        world.write_bytes(b"world")
        loader = "neoforge" if command.argv[-1].startswith(":neoforge:") else "fabric"
        acknowledgement = (
            "RingWorld settings acknowledged by AtlasUiTester on NeoForge: format 5"
            if loader == "neoforge" else
            "RingWorld settings acknowledged by AtlasUiTester: 2048x128, format 5"
        )
        (run_root / "logs/latest.log").write_text(
            "\n".join((*HANDSHAKE_MARKERS[:2], acknowledgement,
                        HANDSHAKE_MARKERS[2], PASS_MARKER)) + "\n", encoding="utf-8"
        )
        for name in CAPTURE_NAMES:
            (run_root / "screenshots" / name).write_bytes(b"\x89PNG\r\n\x1a\n" + b"x" * 256)
        stdout, stderr = paths.logs_directory / "01.stdout.log", paths.logs_directory / "01.stderr.log"
        stdout.write_text("ok", encoding="utf-8")
        stderr.write_text("", encoding="utf-8")
        return ExecutedCommand(
            "BUILD_AND_UNIT", Verdict.PASS, command.argv, 0,
            "2026-08-13T12:00:00+00:00", 1.0, str(stdout), str(stderr), None,
        )

    def test_pass_records_atlas_contract(self) -> None:
        result = run(
            "26.1-fabric", repository_root=self.root, run_id_factory=lambda: RUN_ID,
            provenance_provider=lambda *_: self.provenance, command_executor=self.executor,
        )
        self.assertEqual(result["verdict"], "PASS")
        self.assertEqual(len(result["captures"]), 21)
        self.assertTrue(result["claims"]["revisioned_edit_verified"])
        self.assertTrue(result["claims"]["format5_mapping4_handshake"])
        self.assertTrue(result["claims"]["normal_disconnect_cleared_client_state"])
        terminal = (
            self.root / "dist/qualification/ringworld/26.1/fabric" / RUN_ID /
            "26.1-fabric/evidence/nightly/04-atlas-ui-revision/terminal.json"
        )
        self.assertEqual(json.loads(terminal.read_text(encoding="utf-8"))["cell"], "26.1-fabric")
        handshake_terminal = terminal.parents[1] / "05-client-handshake/terminal.json"
        handshake = json.loads(handshake_terminal.read_text(encoding="utf-8"))
        self.assertEqual(handshake["fixture"], "client-handshake")
        self.assertEqual(handshake["derived_from_fixture"], "atlas-ui-revision")
        self.assertTrue(handshake["claims"]["normal_disconnect_cleared_client_state"])
        self.assertEqual(handshake["captures"], [])

    def test_pre_backport_acknowledgement_is_rejected(self) -> None:
        def old_ack(command, paths, *, ordinal):
            result = self.executor(command, paths, ordinal=ordinal)
            log = paths.run_directory / "run-atlas-ui/logs/latest.log"
            log.write_text(log.read_text(encoding="utf-8").replace("format 5", "format 3"), encoding="utf-8")
            return result
        result = run(
            "26.1-fabric", repository_root=self.root, run_id_factory=lambda: RUN_ID,
            provenance_provider=lambda *_: self.provenance, command_executor=old_ack,
        )
        self.assertEqual(result["verdict"], "FAIL")

    def test_missing_display_capture_cannot_be_replaced_by_another_stage_02_image(self) -> None:
        def wrong_page(command, paths, *, ordinal):
            result = self.executor(command, paths, ordinal=ordinal)
            images = paths.run_directory / "run-atlas-ui/screenshots"
            (images / "atlas-ui-02-display.png").rename(images / "atlas-ui-02-other.png")
            return result
        result = run(
            "26.1-fabric", repository_root=self.root, run_id_factory=lambda: RUN_ID,
            provenance_provider=lambda *_: self.provenance, command_executor=wrong_page,
        )
        self.assertEqual(result["verdict"], "FAIL")

    def test_missing_disposable_world_fails(self) -> None:
        def missing_world(command, paths, *, ordinal):
            result = self.executor(command, paths, ordinal=ordinal)
            next((paths.run_directory / "run-atlas-ui/saves").glob("**/level.dat")).unlink()
            return result
        result = run(
            "26.1-fabric", repository_root=self.root, run_id_factory=lambda: RUN_ID,
            provenance_provider=lambda *_: self.provenance, command_executor=missing_world,
        )
        self.assertEqual(result["verdict"], "FAIL")

    def test_missing_server_acknowledgement_or_teardown_marker_fails(self) -> None:
        def missing_handshake(command, paths, *, ordinal):
            result = self.executor(command, paths, ordinal=ordinal)
            log = paths.run_directory / "run-atlas-ui/logs/latest.log"
            log.write_text(PASS_MARKER + "\n", encoding="utf-8")
            return result
        result = run(
            "26.1-fabric", repository_root=self.root, run_id_factory=lambda: RUN_ID,
            provenance_provider=lambda *_: self.provenance, command_executor=missing_handshake,
        )
        self.assertEqual(result["verdict"], "FAIL")

    def test_out_of_order_handshake_markers_fail(self) -> None:
        def unordered_handshake(command, paths, *, ordinal):
            result = self.executor(command, paths, ordinal=ordinal)
            log = paths.run_directory / "run-atlas-ui/logs/latest.log"
            log.write_text(
                "\n".join((
                    "RingWorld settings acknowledged by AtlasUiTester: 2048x128, format 5",
                    HANDSHAKE_MARKERS[1], HANDSHAKE_MARKERS[0],
                    HANDSHAKE_MARKERS[2], PASS_MARKER,
                )) + "\n", encoding="utf-8"
            )
            return result
        result = run(
            "26.1-fabric", repository_root=self.root, run_id_factory=lambda: RUN_ID,
            provenance_provider=lambda *_: self.provenance, command_executor=unordered_handshake,
        )
        self.assertEqual(result["verdict"], "FAIL")

    def test_neoforge_task_and_dependency_cache(self) -> None:
        manifest = load_manifest(self.root / "config/minecraft-version-matrix.json")
        cell = next(item for item in manifest["cells"] if item["id"] == "26.1-neoforge")
        paths = QualificationPaths.from_cell(self.root, cell, RUN_ID)
        cache = self.root.parent / "reviewed-read-only-cache"
        command = _command(cell, paths, cache)
        self.assertEqual(command.argv[-1], ":neoforge:runAtlasUiClient")
        self.assertIn(("GRADLE_RO_DEP_CACHE", str(cache)), command.environment)

    def test_both_loader_preparers_disable_first_run_onboarding(self) -> None:
        root_build = (ROOT / "build.gradle").read_text(encoding="utf-8")
        neo_build = (ROOT / "neoforge/build.gradle").read_text(encoding="utf-8")
        root_block = root_build[root_build.index('tasks.register("prepareAtlasUiRun")'):
                                root_build.index('tasks.named("runAtlasUiClient")')]
        neo_block = neo_build[neo_build.index("tasks.register('prepareNeoForgeAtlasUiRun')"):
                              neo_build.index("tasks.register('verifyNeoForgeAtlasUiClient')")]
        self.assertIn('onboardAccessibility:false', root_block)
        self.assertIn('onboardAccessibility:false', neo_block)
        self.assertIn('config.setProperty("widthBlocks", "128")', root_block)
        self.assertIn("config.setProperty('widthBlocks', '128')", neo_block)
        self.assertIn('earlyWindowControl = false', neo_block)

    def test_both_loader_runs_supply_independent_build_identity_expectation(self) -> None:
        root_build = (ROOT / "build.gradle").read_text(encoding="utf-8")
        neo_build = (ROOT / "neoforge/build.gradle").read_text(encoding="utf-8")
        self.assertIn(
            '-Dringworld.atlasUiExpectedBuildLabel=${project.release_label} · ${project.mod_version}',
            root_build,
        )
        self.assertIn("'ringworld.atlasUiExpectedBuildLabel'", neo_build)
        self.assertIn('${rootProject.release_label} · ${rootProject.mod_version}', neo_build)

    def test_unattended_fixture_keeps_integrated_server_ticking(self) -> None:
        source = (ROOT / "src/client/java/dev/ringworld/client/AtlasPregenerationUiTestClient.java").read_text(
            encoding="utf-8"
        )
        self.assertIn("client.options.pauseOnLostFocus = false;", source)
        self.assertIn("ClientWorldLifecycle.disconnect(client,", source)
        adapter = (ROOT / "src/client/java/dev/ringworld/client/compat/ClientWorldLifecycle.java").read_text(
            encoding="utf-8"
        )
        self.assertIn("client.level.disconnect()", adapter)
        self.assertIn("client.clearLevel(new TitleScreen())", adapter)
        for name in CAPTURE_NAMES:
            self.assertIn(f'capture(client, "{Path(name).stem}",', source)
        self.assertIn("RingWorldClientSession.isCleared()", source)
        self.assertIn("[atlas-ui-test] settings-v5-mapping-4", source)

    def test_both_loader_verifiers_require_format5_ack_and_disconnect_markers(self) -> None:
        root_build = (ROOT / "build.gradle").read_text(encoding="utf-8")
        neo_build = (ROOT / "neoforge/build.gradle").read_text(encoding="utf-8")
        for marker in HANDSHAKE_MARKERS:
            self.assertIn(marker, root_build)
            self.assertIn(marker, neo_build)
        self.assertIn("AtlasUiTester: 2048x128, format 5", root_build)
        self.assertIn("AtlasUiTester on NeoForge: format 5", neo_build)


if __name__ == "__main__":
    unittest.main()

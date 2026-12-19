#!/usr/bin/env python3
"""Focused pure/local tests for qualified release staging helpers."""

from __future__ import annotations

import json
import hashlib
from pathlib import Path
import tempfile
import unittest
import sys
from unittest.mock import patch

from external_runtime_qualification_adapter import canonical_cells_from_manifest
from minecraft_qualification_model import QualificationPaths
from minecraft_support_contract import SupportContract, contract_from_manifest
from run_minecraft_qualification import load_manifest
from stage_qualified_release import (
    QualifiedStageError, _frozen_build_source, _load_config, _metadata, _render_changelog,
    validate_quick_matrix,
    main,
    _replace_stage,
)
from test_minecraft_qualification_evidence import passing_record


ROOT = Path(__file__).resolve().parents[1]
RUN_ID = "20260827T120000Z-0123456789ab"


class QualifiedReleaseStageTest(unittest.TestCase):
    def test_stage_replacement_restores_previous_export_on_rename_failure(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            target, prepared = root / "stage", root / ".prepared"
            for folder in (target, prepared):
                folder.mkdir()
                (folder / ".ringworld-qualified-stage").write_text("generated\n")
            (target / "old.jar").write_bytes(b"approved export")
            (prepared / "new.jar").write_bytes(b"replacement")
            replace = Path.replace
            def fail_promotion(path, destination):
                if path == prepared:
                    raise OSError("simulated promotion failure")
                return replace(path, destination)
            with patch.object(Path, "replace", fail_promotion), self.assertRaises(OSError):
                _replace_stage(target, prepared)
            self.assertEqual(b"approved export", (target / "old.jar").read_bytes())
            self.assertEqual(b"replacement", (prepared / "new.jar").read_bytes())
            _replace_stage(target, prepared)
            self.assertEqual(b"replacement", (target / "new.jar").read_bytes())
            self.assertFalse((target / "old.jar").exists())

    def test_stage_replacement_preserves_unrecognized_directory(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            target, prepared = root / "stage", root / ".prepared"
            target.mkdir(); prepared.mkdir()
            (target / "keep.txt").write_text("user file")
            with self.assertRaises(QualifiedStageError):
                _replace_stage(target, prepared)
            self.assertEqual("user file", (target / "keep.txt").read_text())

    def test_cli_requires_explicit_candidate_group_and_release_inputs(self) -> None:
        from contextlib import redirect_stderr
        from io import StringIO
        arguments = {"--manifest": "matrix.json", "--config": "release.json", "--changelog": "notes.md"}
        for omitted in arguments:
            argv = ["stage_qualified_release.py", "--quick-run-id", RUN_ID, "--from-frozen"]
            for name, value in arguments.items():
                if name != omitted:
                    argv.extend((name, value))
            with self.subTest(omitted=omitted), patch.object(sys, "argv", argv), \
                    patch("stage_qualified_release.stage_qualified_release") as stage, \
                    redirect_stderr(StringIO()), self.assertRaises(SystemExit) as error:
                main()
            self.assertEqual(2, error.exception.code)
            stage.assert_not_called()

    def test_frozen_materialization_provenance_is_hash_bound_and_public(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            repository = Path(temporary)
            evidence = repository / "strict.json"
            evidence.write_text(json.dumps({"provenance": {"commit": "a" * 40}}))
            records = ({"cell": "26.2-fabric", "path": "strict.json",
                        "sha256": hashlib.sha256(evidence.read_bytes()).hexdigest()},)
            completed = type("Completed", (), {"returncode": 0, "stdout": "  origin/main\n"})()
            with patch("stage_qualified_release.subprocess.run", return_value=completed):
                source = _frozen_build_source(repository, records, "fabric")
            self.assertEqual("a" * 40, source["revision"])
            with self.assertRaisesRegex(QualifiedStageError, "changed"):
                _frozen_build_source(repository, ({**records[0], "sha256": "0" * 64},), "fabric")
            evidence.write_text(json.dumps({"provenance": {"commit": "BAD"}}))
            records = ({**records[0], "sha256": hashlib.sha256(evidence.read_bytes()).hexdigest()},)
            with self.assertRaisesRegex(QualifiedStageError, "valid frozen build commit"):
                _frozen_build_source(repository, records, "fabric")

    def test_release_identity_must_match_each_current_group_even_if_other_fields_are_valid(self) -> None:
        template = ROOT / "deploy/qualified/26.2-release.json"
        with tempfile.TemporaryDirectory() as temporary:
            config = Path(temporary) / "test.json"
            for path in (ROOT / "config").glob("minecraft-version-matrix*.json"):
                contract = contract_from_manifest(load_manifest(path))
                value = json.loads(template.read_text(encoding="utf-8"))
                value.update(artifact_version=contract.artifact_version, release_label=contract.candidate_label,
                             game_versions=list(contract.versions))
                for loader in ("fabric", "neoforge"):
                    value["modrinth"][f"{loader}_version_number"] = f"{contract.candidate_version}-{loader}+mc{contract.oldest}"
                config.write_text(json.dumps(value), encoding="utf-8")
                self.assertEqual(value, _load_config(config, contract))
                value["release_label"] = "1.5"
                config.write_text(json.dumps(value), encoding="utf-8")
                with self.assertRaisesRegex(QualifiedStageError, "candidate version"):
                    _load_config(config, contract)

    def test_checked_in_26_2_release_inputs_are_separate_and_renderable(self) -> None:
        manifest = load_manifest(ROOT / "config/minecraft-version-matrix-26.2.json")
        current = contract_from_manifest(manifest)
        with self.assertRaisesRegex(QualifiedStageError, "candidate version"):
            _load_config(ROOT / "deploy/qualified/26.2-release.json", current)
        manifest.pop("candidate_version")
        manifest["schema_version"] = 1
        config = _load_config(ROOT / "deploy/qualified/26.2-release.json", contract_from_manifest(manifest))
        self.assertEqual(["26.2"], config["game_versions"])
        self.assertEqual("1.1.0+mc26.2", config["artifact_version"])
        for loader in ("fabric", "neoforge"):
            source = "https://github.com/Delaser/RingWorld/commit/" + "b" * 40
            notes = _render_changelog((ROOT / "deploy/qualified/26.2-changelog.md").read_text(), loader, source)
            self.assertNotIn("{{", notes)
            self.assertIn(source, notes)
            self.assertIn("pre-upgrade backup", notes)
            modrinth, curseforge = _metadata(config, loader, notes)
            self.assertEqual(["26.2"], modrinth["game_versions"])
            self.assertEqual(["26.2"], curseforge["game_versions"])
            self.assertTrue(modrinth["version_number"].endswith("+mc26.2"))

    @staticmethod
    def _write_26_2_quick(repository: Path) -> tuple[dict, SupportContract, dict[str, str]]:
        manifest = load_manifest(ROOT / "config/minecraft-version-matrix-26.2.json")
        contract = contract_from_manifest(manifest)
        canonical = canonical_cells_from_manifest(manifest["cells"])
        hashes: dict[str, str] = {}
        for cell in manifest["cells"]:
            paths = QualificationPaths.from_cell(repository, cell, RUN_ID)
            loader = cell["loader"]
            candidate = paths.run_root / f"frozen-candidates/{loader}/ringworld-qualification.jar"
            candidate.parent.mkdir(parents=True, exist_ok=True)
            candidate.write_bytes(("candidate-" + loader).encode())
            digest = hashlib.sha256(candidate.read_bytes()).hexdigest()
            hashes[loader] = digest
            record = passing_record()
            record["cell"] = {field: canonical[cell["id"]][field] for field in (
                "id", "minecraft_version", "loader", "port", "world_config",
            )}
            identity = contract.range_identities()[loader]
            record["frozen_candidate"].update({  # type: ignore[index]
                "source_sha256": digest, "installed_sha256": digest, **identity,
            })
            record["runtime_inventory"][0]["sha256"] = digest  # type: ignore[index]
            record["same_file"] = {  # type: ignore[index]
                "group": contract.group + "-" + loader, "sha256": digest,
                "cell_ids": list(contract.cell_ids(loader)),
            }
            paths.evidence_directory.mkdir(parents=True, exist_ok=True)
            (paths.evidence_directory / "strict-terminal-evidence.json").write_text(json.dumps(record))
        return manifest, contract, hashes

    def test_config_is_exact_and_loader_metadata_is_separate(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "release.json"
            source = Path("deploy/qualified/26.1.x-release.json")
            path.write_bytes(source.read_bytes())
            config = _load_config(path)
            changelog = _render_changelog(
                Path("deploy/qualified/26.1.x-changelog.md").read_text(),
                "fabric", "https://github.com/Delaser/RingWorld/commit/" + "a" * 40,
            )
            fabric_modrinth, fabric_curseforge = _metadata(config, "fabric", changelog)
            neo_modrinth, neo_curseforge = _metadata(config, "neoforge", changelog)
            self.assertEqual(["26.1", "26.1.1", "26.1.2"], fabric_modrinth["game_versions"])
            self.assertEqual("required", fabric_modrinth["dependencies"][0]["dependency_type"])
            self.assertEqual("requiredDependency", fabric_curseforge["relations"][0]["relation_type"])
            self.assertEqual([], neo_modrinth["dependencies"])
            self.assertEqual([], neo_curseforge["relations"])

    def test_rejects_unreviewed_version_and_missing_source_placeholder(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "release.json"
            config = json.loads(Path("deploy/qualified/26.1.x-release.json").read_text())
            config["game_versions"].append("26.2")
            path.write_text(json.dumps(config))
            with self.assertRaisesRegex(QualifiedStageError, "exactly match"):
                _load_config(path)
        with self.assertRaisesRegex(QualifiedStageError, "source placeholder"):
            _render_changelog("no source", "fabric", "https://example.invalid")

    def test_changelog_substitutions_are_complete(self) -> None:
        source_url = "https://github.com/Delaser/RingWorld/commit/" + "b" * 40
        rendered = _render_changelog(
            Path("deploy/qualified/26.1.x-changelog.md").read_text(), "neoforge", source_url,
        )
        self.assertIn("NeoForge", rendered)
        self.assertIn(source_url, rendered)
        self.assertNotIn("{{", rendered)

    def test_config_and_metadata_follow_a_single_version_candidate_group(self) -> None:
        contract = SupportContract("26.2", ("26.2",), ("26.2.0.69",))
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "release.json"
            config = json.loads(Path("deploy/qualified/26.1.x-release.json").read_text())
            config.update({"artifact_version": "1.2.0+mc26.2", "release_label": "1.2", "game_versions": ["26.2"]})
            config["modrinth"].update({"fabric_version_number": "1.2.0-fabric+mc26.2",
                                       "neoforge_version_number": "1.2.0-neoforge+mc26.2"})
            path.write_text(json.dumps(config))
            loaded = _load_config(path, contract)
            modrinth, _ = _metadata(loaded, "fabric", "notes")
            self.assertIn("Minecraft 26.2", modrinth["name"])
            self.assertIn("RingWorld 1.2", modrinth["name"])
            config["game_versions"] = ["26.1"]
            path.write_text(json.dumps(config))
            with self.assertRaisesRegex(QualifiedStageError, "candidate group"):
                _load_config(path, contract)
            with self.assertRaisesRegex(QualifiedStageError, "reviewed support contract"):
                _load_config(path, "26.2")  # type: ignore[arg-type]

    def test_config_rejects_stale_public_version_and_wrong_project(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / "release.json"
            original = json.loads((ROOT / "deploy/qualified/26.1.x-release.json").read_text())
            for field, value in (("fabric_version_number", "1.0.0-fabric+mc26.1"),
                                 ("project_id", "wrong-project")):
                with self.subTest(field=field):
                    config = json.loads(json.dumps(original))
                    config["modrinth"][field] = value
                    path.write_text(json.dumps(config))
                    with self.assertRaises(QualifiedStageError):
                        _load_config(path)

    def test_26_2_quick_matrix_requires_every_matching_passed_cell(self) -> None:
        with tempfile.TemporaryDirectory() as temporary:
            # QualificationPaths resolves its root.  The public helper must
            # therefore also use that canonical root when it records evidence.
            repository = Path(temporary)
            manifest, contract, hashes = self._write_26_2_quick(repository)
            observed, records = validate_quick_matrix(repository, manifest, RUN_ID, contract)
            self.assertEqual(hashes, observed)
            self.assertEqual({"26.2-fabric", "26.2-neoforge"}, {record["cell"] for record in records})

            neo = next(cell for cell in manifest["cells"] if cell["loader"] == "neoforge")
            neo_paths = QualificationPaths.from_cell(repository, neo, RUN_ID)
            evidence = neo_paths.evidence_directory / "strict-terminal-evidence.json"
            evidence.unlink()
            with self.assertRaisesRegex(QualifiedStageError, "strict quick evidence"):
                validate_quick_matrix(repository, manifest, RUN_ID, contract)

            self._write_26_2_quick(repository)
            expected = canonical_cells_from_manifest(manifest["cells"])[neo["id"]]
            failed = {"schema_version": 1, "verdict": "FAIL", "cell": {
                field: expected[field] for field in ("id", "minecraft_version", "loader", "port", "world_config")
            }, "reason": "test"}
            evidence.write_text(json.dumps(failed))
            with self.assertRaisesRegex(QualifiedStageError, "does not bind"):
                validate_quick_matrix(repository, manifest, RUN_ID, contract)

            self._write_26_2_quick(repository)
            record = json.loads(evidence.read_text())
            wrong = "f" * 64
            record["frozen_candidate"]["source_sha256"] = wrong
            record["frozen_candidate"]["installed_sha256"] = wrong
            record["runtime_inventory"][0]["sha256"] = wrong
            record["same_file"]["sha256"] = wrong
            evidence.write_text(json.dumps(record))
            with self.assertRaisesRegex(QualifiedStageError, "does not bind"):
                validate_quick_matrix(repository, manifest, RUN_ID, contract)

            with self.assertRaisesRegex(QualifiedStageError, "does not match"):
                validate_quick_matrix(repository, manifest, RUN_ID, SupportContract("wrong", ("26.2",), ("26.2.0.69",)))
            with self.assertRaisesRegex(QualifiedStageError, "reviewed support contract"):
                validate_quick_matrix(repository, manifest, RUN_ID, "26.2")  # type: ignore[arg-type]


if __name__ == "__main__":
    unittest.main()

"""Version-extension tests: new reviewed manifests must not require code edits."""
from __future__ import annotations

import json
from pathlib import Path
import tempfile
import unittest

from minecraft_support_contract import LEGACY_CONTRACT, contract_from_manifest
from validate_minecraft_version_matrix import validate_manifest
from minecraft_frozen_candidate import FrozenCandidateError, inspect_frozen_candidate, verify_same_file_coverage
from run_minecraft_qualification import _full_loader_triplet, frozen_candidate_plan
from minecraft_qualification_model import required_dependency_properties
from test_minecraft_frozen_candidate import write_candidate

ROOT = Path(__file__).resolve().parents[1]


class SupportContractTest(unittest.TestCase):
    def manifest(self):
        return json.loads((ROOT / "config/minecraft-version-matrix-26.2.json").read_text())

    def test_historical_manifest_preserves_exact_contract(self):
        manifest = json.loads((ROOT / "config/minecraft-version-matrix.json").read_text())
        manifest.pop("candidate_version")
        manifest["schema_version"] = 1
        self.assertEqual(LEGACY_CONTRACT, contract_from_manifest(manifest))

    def test_all_release_groups_freeze_the_same_public_identity_on_their_oldest_abi(self):
        for suffix, oldest in (("", "26.1"), ("-26.2", "26.2"), ("-26.3", "26.3"), ("-26.4", "26.4")):
            manifest = json.loads((ROOT / f"config/minecraft-version-matrix{suffix}.json").read_text())
            self.assertEqual([], validate_manifest(manifest))
            contract = contract_from_manifest(manifest)
            for loader in ("fabric", "neoforge"):
                with self.subTest(group=contract.group, loader=loader), tempfile.TemporaryDirectory() as folder:
                    cell = next(cell for cell in manifest["cells"] if cell["id"] == f"{oldest}-{loader}")
                    argv = frozen_candidate_plan(cell, ROOT, "candidate-test", contract=contract).command.argv
                    self.assertIn(f"-Pmod_version=1.6.1+mc{oldest}", argv)
                    self.assertIn("-Prelease_label=1.6.1", argv)
                    pins = dict(required_dependency_properties(cell))
                    self.assertEqual(len(pins), 5)
                    for key, value in pins.items():
                        self.assertEqual(argv.count(f"-P{key}={value}"), 1)
                    path = Path(folder) / "old.jar"
                    write_candidate(path, loader, source_version=oldest,
                                    minecraft_range=contract.minecraft_range(loader), loader_range=contract.neoforge_range)
                    with self.assertRaisesRegex(FrozenCandidateError, "oldest ABI identity"):
                        inspect_frozen_candidate(path, loader, contract=contract)

    def test_26_4_patch_pair_requires_the_same_bounded_oldest_abi_candidate(self):
        manifest = json.loads((ROOT / "config/minecraft-version-matrix-26.4.json").read_text())
        contract = contract_from_manifest(manifest)
        self.assertEqual(("26.4", "26.4.1"), contract.versions)
        self.assertEqual(">=26.4 <=26.4.1", contract.minecraft_range("fabric"))
        self.assertEqual("[26.4,26.4.1]", contract.minecraft_range("neoforge"))
        self.assertEqual("[26.4.0.0-beta,26.4.1.7-beta]", contract.neoforge_range)
        for loader in ("fabric", "neoforge"):
            with self.subTest(loader=loader), tempfile.TemporaryDirectory() as directory:
                oldest, patch = _full_loader_triplet(manifest["cells"], loader, contract)
                self.assertEqual(contract.cell_ids(loader), (oldest["id"], patch["id"]))
                self.assertIsNone(_full_loader_triplet([oldest], loader, contract))
                self.assertIsNone(_full_loader_triplet([patch], loader, contract))
                plan = frozen_candidate_plan(oldest, ROOT, "patch-pair", contract=contract)
                self.assertIn("-Pminecraft_version=26.4", plan.command.argv)
                self.assertIn("-PringQualificationMinecraftRange=" + contract.minecraft_range(loader),
                              plan.command.argv)
                path = Path(directory) / "frozen.jar"
                write_candidate(path, loader, version=contract.artifact_version, label=contract.release_label(loader),
                                minecraft_range=contract.minecraft_range(loader), loader_range=contract.neoforge_range)
                inspection = inspect_frozen_candidate(path, loader, contract=contract)
                cells = {oldest["id"]: inspection}
                with self.assertRaises(FrozenCandidateError):
                    verify_same_file_coverage(loader, cells, contract=contract)
                cells[patch["id"]] = inspection
                coverage = verify_same_file_coverage(loader, cells, contract=contract)
                self.assertEqual(contract.versions, coverage.minecraft_versions)

    def test_release_manifest_rejects_missing_or_ambiguous_candidate_identity(self):
        for version in (None, 1.6, "1.6", "1.6.0-beta", "1.6.0+mc26.1", "01.6.0", "1.6.0\n"):
            manifest = self.manifest()
            manifest["candidate_version"] = version
            self.assertTrue(validate_manifest(manifest))
            with self.assertRaisesRegex(ValueError, "candidate_version"):
                contract_from_manifest(manifest)
        manifest.pop("candidate_version")
        self.assertTrue(validate_manifest(manifest))
        manifest = self.manifest()
        manifest["schema_version"] = 1
        self.assertTrue(validate_manifest(manifest))

    def test_new_line_build_and_inspection_are_manifest_driven(self):
        for version, neo in (("26.2", "26.2.0.69"), ("27.4", "27.4.0.1")):
            with self.subTest(version=version), tempfile.TemporaryDirectory() as directory:
                manifest = self.manifest()
                manifest["line"] = version
                for cell in manifest["cells"]:
                    cell["id"] = f"{version}-{cell['loader']}"
                    cell["minecraft"]["version"] = version
                    for dep in cell["dependencies"]:
                        if dep["coordinate"] == "net.neoforged:neoforge":
                            dep["version"] = neo
                contract = contract_from_manifest(manifest)
                self.assertEqual((version,), contract.versions)
                for cell in manifest["cells"]:
                    loader = cell["loader"]
                    self.assertEqual((cell,), _full_loader_triplet(manifest["cells"], loader, contract))
                    plan = frozen_candidate_plan(cell, ROOT, "extension-test", contract=contract)
                    self.assertIn(f"-Pminecraft_version={version}", plan.command.argv)
                    self.assertIn(f"-PringQualificationMinecraftRange={contract.minecraft_range(loader)}", plan.command.argv)
                    path = Path(directory) / f"{loader}.jar"
                    write_candidate(path, loader, source_version=version, version=contract.artifact_version,
                                    label=contract.release_label(loader),
                                    minecraft_range=contract.minecraft_range(loader), loader_range=contract.neoforge_range)
                    inspection = inspect_frozen_candidate(path, loader, contract=contract)
                    coverage = verify_same_file_coverage(loader, {cell["id"]: inspection}, contract=contract)
                    self.assertEqual(contract.versions, coverage.minecraft_versions)
                    self.assertEqual(version, coverage.group)

    def test_missing_loader_and_mismatched_neoforge_are_rejected(self):
        manifest = self.manifest()
        manifest["cells"].pop()
        with self.assertRaisesRegex(ValueError, "matching"):
            contract_from_manifest(manifest)
        manifest = self.manifest()
        for dependency in manifest["cells"][1]["dependencies"]:
            if dependency["coordinate"] == "net.neoforged:neoforge":
                dependency["version"] = "26.1.2.99"
        with self.assertRaisesRegex(ValueError, "does not match"):
            contract_from_manifest(manifest)

    def test_both_builds_pin_companion_project_configuration(self):
        for cell in self.manifest()["cells"]:
            properties = dict(required_dependency_properties(cell))
            self.assertEqual("1.17.20", properties["loom_version"])
            self.assertEqual("0.158.0+26.2", properties["fabric_api_version"])
            self.assertEqual("26.2.0.69", properties["neoforge_version"])
            self.assertEqual("2.0.144", properties["moddevgradle_version"])

    def test_partial_selection_cannot_claim_complete_group(self):
        manifest = json.loads((ROOT / "config/minecraft-version-matrix.json").read_text())
        self.assertIsNone(_full_loader_triplet(manifest["cells"][:2], "fabric", contract_from_manifest(manifest)))

    def test_patch_gaps_cannot_widen_metadata_beyond_tested_versions(self):
        manifest = json.loads((ROOT / "config/minecraft-version-matrix.json").read_text())
        manifest["cells"] = [c for c in manifest["cells"] if c["minecraft"]["version"] != "26.1.1"]
        with self.assertRaisesRegex(ValueError, "gaps"):
            contract_from_manifest(manifest)


if __name__ == "__main__":
    unittest.main()

#!/usr/bin/env python3
"""Stage one manifest-qualified RingWorld candidate group without publishing it."""

from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import stat
import subprocess
import tempfile
import re
from typing import Any, Mapping, Sequence
import zipfile

from external_runtime_qualification_adapter import (
    canonical_cells_from_manifest,
    reviewed_range_identities,
)
from minecraft_qualification_evidence import TerminalEvidenceError, validate_terminal_evidence
from minecraft_qualification_model import QualificationPaths, Verdict, require_safe_identifier
from minecraft_support_contract import LEGACY_CONTRACT, SupportContract, contract_from_manifest
from release_candidate_equivalence import (
    ReleaseEquivalenceError,
    materialize_release_candidate,
    verify_release_candidate_equivalence,
)
from run_minecraft_qualification import load_manifest
from stage_modrinth_release import (
    GITHUB_COMMIT_PREFIX,
    PUBLIC_REPOSITORY,
    SOURCE_URL_PLACEHOLDER,
    VerificationError,
    current_public_source,
)


FORMAT = 1
MARKER = ".ringworld-qualified-stage"
LOADERS = ("fabric", "neoforge")
SHA256 = frozenset("0123456789abcdef")
_PUBLIC_VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+\+mc[0-9]+\.[0-9]+(?:\.[0-9]+)?")
_RELEASE_LABEL = re.compile(r"[0-9]+(?:\.[0-9]+)*")


class QualifiedStageError(ValueError):
    """Qualified evidence, candidates, or staging inputs are invalid."""


def _digest(path: Path, algorithm: str) -> str:
    digest = hashlib.new(algorithm)
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _regular(path: Path, label: str) -> Path:
    try:
        info = path.lstat()
    except OSError as error:
        raise QualifiedStageError(f"{label} is unavailable") from error
    if not stat.S_ISREG(info.st_mode) or path.is_symlink():
        raise QualifiedStageError(f"{label} must be a non-symlink regular file")
    return path


def _load_config(path: Path, contract: SupportContract = LEGACY_CONTRACT) -> dict[str, Any]:
    if not isinstance(contract, SupportContract):
        raise QualifiedStageError("release config requires a reviewed support contract")
    try:
        value = json.loads(_regular(path, "release config").read_text(encoding="utf-8"))
    except (OSError, UnicodeError, json.JSONDecodeError) as error:
        raise QualifiedStageError("release config is invalid") from error
    if not isinstance(value, dict):
        raise QualifiedStageError("release config must be an object")
    required = {"artifact_version", "release_label", "game_versions", "modrinth", "curseforge", "rollback"}
    if set(value) != required:
        raise QualifiedStageError("release config fields do not match the qualified schema")
    versions = value["game_versions"]
    if versions != list(contract.versions):
        raise QualifiedStageError("release config game versions must exactly match its candidate group")
    artifact, label = value["artifact_version"], value["release_label"]
    if not isinstance(artifact, str) or _PUBLIC_VERSION.fullmatch(artifact) is None \
            or not artifact.endswith("+mc" + contract.oldest) \
            or not isinstance(label, str) or _RELEASE_LABEL.fullmatch(label) is None:
        raise QualifiedStageError("release config has an unsafe public identity for its candidate group")
    if not contract.accepts_release(artifact, label):
        raise QualifiedStageError("release config does not match the manifest candidate version and label")
    modrinth = value["modrinth"]
    curseforge = value["curseforge"]
    if not isinstance(modrinth, Mapping) or not isinstance(curseforge, Mapping) \
            or modrinth.get("project_id") != "ringworld" \
            or modrinth.get("fabric_api_project_id") != "P7dR8mSH" \
            or curseforge.get("project_id") != 1645598 \
            or curseforge.get("fabric_api_project_id") != 306612:
        raise QualifiedStageError("release config must target the official projects and dependencies")
    release_version, game_version = artifact.split("+mc")
    if any(modrinth.get(f"{loader}_version_number") != f"{release_version}-{loader}+mc{game_version}"
           for loader in LOADERS):
        raise QualifiedStageError("public version numbers must match the runtime artifact and loader")
    return value


def _frozen_candidate(repository: Path, manifest: Mapping[str, Any], loader: str, run_id: str) -> Path:
    matches: list[Path] = []
    for cell in manifest.get("cells", ()):
        if isinstance(cell, Mapping) and cell.get("loader") == loader:
            paths = QualificationPaths.from_cell(repository, cell, run_id)
            candidate = paths.run_root / f"frozen-candidates/{loader}/ringworld-qualification.jar"
            if candidate.exists():
                matches.append(candidate)
    if len(matches) != 1:
        raise QualifiedStageError(f"quick run must retain exactly one {loader} frozen candidate")
    return _regular(matches[0], f"{loader} frozen candidate")


def validate_quick_matrix(
    repository: Path, manifest: Mapping[str, Any], run_id: str, contract: SupportContract = LEGACY_CONTRACT,
) -> tuple[dict[str, str], tuple[dict[str, str], ...]]:
    repository = Path(repository).resolve(strict=False)
    require_safe_identifier(run_id, "quick run id")
    if not isinstance(contract, SupportContract):
        raise QualifiedStageError("quick matrix requires a reviewed support contract")
    try:
        manifest_contract = contract_from_manifest(manifest)
    except ValueError as error:
        raise QualifiedStageError("reviewed manifest does not define a candidate group") from error
    if contract != manifest_contract:
        raise QualifiedStageError("supplied support contract does not match the reviewed manifest")
    cells = manifest.get("cells")
    if not isinstance(cells, Sequence) or isinstance(cells, (str, bytes)) or len(cells) != len(contract.versions) * len(LOADERS):
        raise QualifiedStageError("reviewed manifest does not contain every candidate-group loader cell")
    canonical = canonical_cells_from_manifest(cells)
    ranges = reviewed_range_identities(contract)
    candidates = {loader: _frozen_candidate(repository, manifest, loader, run_id) for loader in LOADERS}
    candidate_hashes = {loader: _digest(path, "sha256") for loader, path in candidates.items()}
    records: list[dict[str, str]] = []
    for cell in cells:
        if not isinstance(cell, Mapping):
            raise QualifiedStageError("reviewed manifest contains a malformed cell")
        paths = QualificationPaths.from_cell(repository, cell, run_id)
        evidence = _regular(paths.evidence_directory / "strict-terminal-evidence.json", "strict quick evidence")
        try:
            raw = json.loads(evidence.read_text(encoding="utf-8"))
            terminal = validate_terminal_evidence(raw, canonical, ranges)
        except (OSError, UnicodeError, json.JSONDecodeError, TerminalEvidenceError) as error:
            raise QualifiedStageError(f"{cell.get('id')} strict quick evidence is invalid") from error
        loader = str(cell.get("loader"))
        if terminal.verdict != Verdict.PASS.value or terminal.cell_id != cell.get("id") \
                or terminal.candidate_sha256 != candidate_hashes.get(loader):
            raise QualifiedStageError(f"{cell.get('id')} does not bind the retained frozen candidate")
        records.append({
            "cell": str(cell["id"]),
            "path": evidence.relative_to(repository).as_posix(),
            "sha256": _digest(evidence, "sha256"),
        })
    return candidate_hashes, tuple(records)


def _frozen_build_source(repository: Path, records: Sequence[Mapping[str, str]], loader: str) -> dict[str, str]:
    commits: set[str] = set()
    for record in records:
        if not record["cell"].endswith("-" + loader):
            continue
        path = repository / record["path"]
        if _digest(path, "sha256") != record["sha256"]:
            raise QualifiedStageError("quick evidence changed while reading frozen build provenance")
        try:
            provenance = json.loads(path.read_text(encoding="utf-8")).get("provenance")
        except (OSError, UnicodeError, json.JSONDecodeError) as error:
            raise QualifiedStageError("quick evidence provenance is unreadable") from error
        commit = provenance.get("commit") if isinstance(provenance, Mapping) else None
        if not isinstance(commit, str) or re.fullmatch(r"[0-9a-f]{40}", commit) is None:
            raise QualifiedStageError("quick evidence has no valid frozen build commit")
        commits.add(commit)
    if len(commits) != 1:
        raise QualifiedStageError("quick evidence has conflicting frozen build commits")
    commit = commits.pop()
    contained = subprocess.run(["git", "branch", "-r", "--contains", commit], cwd=repository,
                               capture_output=True, text=True, check=False)
    if contained.returncode != 0 or not any(line.strip().startswith("origin/") for line in contained.stdout.splitlines()):
        raise QualifiedStageError("frozen build commit is not in pushed public Git history")
    return {"revision": commit, "url": GITHUB_COMMIT_PREFIX + commit}


def _inventory(jar: Path) -> list[dict[str, Any]]:
    with zipfile.ZipFile(jar) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise QualifiedStageError("release jar contains duplicate archive members")
        return [
            {"path": item.filename, "size": item.file_size,
             "sha256": hashlib.sha256(archive.read(item)).hexdigest()}
            for item in sorted(archive.infolist(), key=lambda entry: entry.filename)
            if not item.is_dir()
        ]


def _render_changelog(template: str, loader: str, source_url: str) -> str:
    if template.count(SOURCE_URL_PLACEHOLDER) != 1:
        raise QualifiedStageError("qualified changelog must contain one source placeholder")
    note = ("Install the matching Fabric Loader and Fabric API for your "
            "Minecraft patch. RingWorld is required on the server and every client."
            if loader == "fabric" else
            "Install the matching NeoForge build for your Minecraft patch. RingWorld is "
            "required on the server and every client.")
    return (template.replace("{{LOADER}}", "Fabric" if loader == "fabric" else "NeoForge")
            .replace("{{INSTALL_NOTE}}", note)
            .replace(SOURCE_URL_PLACEHOLDER, source_url))


def _metadata(config: Mapping[str, Any], loader: str, changelog: str) -> tuple[dict[str, Any], dict[str, Any]]:
    versions = list(config["game_versions"])
    version_label = versions[0] if len(versions) == 1 else versions[0] + "–" + versions[-1]
    release_label = config["release_label"]
    modrinth = config["modrinth"]
    curseforge = config["curseforge"]
    dependencies = ([{"project_id": modrinth["fabric_api_project_id"], "dependency_type": "required"}]
                    if loader == "fabric" else [])
    modrinth_record = {
        "project_id": modrinth["project_id"],
        "name": f"RingWorld {release_label} for Minecraft {version_label} ({'Fabric' if loader == 'fabric' else 'NeoForge'})",
        "version_number": modrinth[f"{loader}_version_number"],
        "version_type": "release", "featured": True,
        "game_versions": versions, "loaders": [loader],
        "dependencies": dependencies, "changelog": changelog,
    }
    relations = ([{"project_id": curseforge["fabric_api_project_id"], "relation_type": "requiredDependency"}]
                 if loader == "fabric" else [])
    curseforge_record = {
        "project_id": curseforge["project_id"],
        "display_name": f"RingWorld {release_label} for {'Fabric' if loader == 'fabric' else 'NeoForge'}",
        "release_type": "release", "game_versions": versions,
        "loader": loader, "relations": relations, "changelog": changelog,
        "execution": "manual_owner_authorization_required",
    }
    return modrinth_record, curseforge_record


def _replace_stage(target: Path, prepared: Path) -> None:
    if not target.exists():
        prepared.replace(target)
        return
    marker = target / MARKER
    if target.is_symlink() or not marker.is_file() or marker.read_text(encoding="utf-8") != "generated\n":
        raise QualifiedStageError(f"refusing to replace unrecognized stage {target}")
    previous = prepared.with_name(prepared.name + "-previous")
    target.replace(previous)
    try:
        prepared.replace(target)
    except Exception:
        previous.replace(target)
        raise
    shutil.rmtree(previous)


def stage_qualified_release(
    *, repository: Path, manifest_path: Path, quick_run_id: str,
    fabric_jar: Path | None, neoforge_jar: Path | None, config_path: Path,
    changelog_path: Path, output_root: Path,
    from_frozen: bool = False,
) -> Path:
    repository = repository.resolve(strict=True)
    operator_source = current_public_source(repository)
    manifest = load_manifest(_regular(manifest_path, "qualification manifest"))
    contract = contract_from_manifest(manifest)
    config = _load_config(config_path, contract)
    frozen_hashes, evidence = validate_quick_matrix(repository, manifest, quick_run_id, contract)
    frozen = {loader: _frozen_candidate(repository, manifest, loader, quick_run_id) for loader in LOADERS}
    if from_frozen:
        if fabric_jar is not None or neoforge_jar is not None:
            raise QualifiedStageError("--from-frozen does not accept caller-supplied release jars")
        sources = [_frozen_build_source(repository, evidence, loader) for loader in LOADERS]
        if len({item["revision"] for item in sources}) != 1:
            raise QualifiedStageError("frozen candidates were built from conflicting commits")
        source = sources[0]
    else:
        if fabric_jar is None or neoforge_jar is None:
            raise QualifiedStageError("staging requires both release jars unless --from-frozen is selected")
        source = operator_source
    jars = ({"fabric": _regular(fabric_jar, "Fabric release jar"),
             "neoforge": _regular(neoforge_jar, "NeoForge release jar")}
            if not from_frozen else {})
    materialized: tempfile.TemporaryDirectory[str] | None = None
    if from_frozen:
        materialized = tempfile.TemporaryDirectory(prefix="ringworld-qualified-materialized-")
        root = Path(materialized.name)
        try:
            for loader in LOADERS:
                candidate = root / (f"ringworld-{config['artifact_version']}.jar" if loader == "fabric"
                                    else f"ringworld-neoforge-{config['artifact_version']}.jar")
                result = materialize_release_candidate(
                    frozen[loader], candidate, loader=loader, expected_license=(repository / "LICENSE").read_bytes(),
                    release_version=config["artifact_version"], release_label=config["release_label"], contract=contract,
                )
                if result.qualification.sha256 != frozen_hashes[loader]:
                    raise QualifiedStageError(f"{loader} materialization does not bind the quick candidate")
                jars[loader] = candidate
        except Exception:
            materialized.cleanup()
            raise
    equivalence: dict[str, Any] = {}
    try:
        for loader in LOADERS:
            result = verify_release_candidate_equivalence(
                frozen[loader], jars[loader], loader=loader,
                expected_license=(repository / "LICENSE").read_bytes(),
                release_version=config["artifact_version"], release_label=config["release_label"],
                contract=contract,
            )
            if result.qualification.sha256 != frozen_hashes[loader]:
                raise QualifiedStageError(f"{loader} equivalence does not bind the quick candidate")
            equivalence[loader] = result
        if current_public_source(repository) != operator_source:
            raise QualifiedStageError("public source changed while staging")
    except Exception:
        if materialized is not None:
            materialized.cleanup()
        raise
    template = _regular(changelog_path, "qualified changelog").read_text(encoding="utf-8")
    target = output_root / config["artifact_version"]
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = Path(tempfile.mkdtemp(prefix=".qualified-stage-", dir=target.parent))
    try:
        for loader in LOADERS:
            folder = temporary / loader
            folder.mkdir()
            staged_jar = folder / jars[loader].name
            shutil.copy2(jars[loader], staged_jar)
            changelog = _render_changelog(template, loader, source["url"])
            modrinth, curseforge = _metadata(config, loader, changelog)
            hashes = {"sha256": _digest(staged_jar, "sha256"), "sha512": _digest(staged_jar, "sha512")}
            manifest_record = {
                "format": FORMAT, "generated": True, "loader": loader,
                "artifact_version": config["artifact_version"], "release_label": config["release_label"],
                "upload_file": staged_jar.name, "upload_file_only": True,
                "size": staged_jar.stat().st_size, "hashes": hashes,
                "source": source, "game_versions": config["game_versions"],
                "staging_operator_provenance": operator_source,
                "quick_run_id": quick_run_id, "quick_evidence": list(evidence),
                "frozen_candidate_sha256": frozen_hashes[loader],
                "equivalence_allowed_differences": list(equivalence[loader].allowed_differences),
                "rollback": config["rollback"],
                "publication_action": "manual_owner_authorization_required",
            }
            (folder / "STAGING-MANIFEST.json").write_text(json.dumps(manifest_record, indent=2) + "\n")
            (folder / "ARCHIVE-INVENTORY.json").write_text(json.dumps(_inventory(staged_jar), indent=2) + "\n")
            (folder / "MODRINTH-VERSION.json").write_text(json.dumps(modrinth, indent=2) + "\n")
            (folder / "CURSEFORGE-UPLOAD.json").write_text(json.dumps(curseforge, indent=2) + "\n")
            (folder / "CHANGELOG.md").write_text(changelog, encoding="utf-8")
            (folder / "SHA256SUMS.txt").write_text(f"{hashes['sha256']}  {staged_jar.name}\n")
        (temporary / MARKER).write_text("generated\n")
        _replace_stage(target, temporary)
    except Exception:
        shutil.rmtree(temporary, ignore_errors=True)
        raise
    finally:
        if materialized is not None:
            materialized.cleanup()
    return target


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--quick-run-id", required=True)
    parser.add_argument("--fabric-jar", type=Path)
    parser.add_argument("--neoforge-jar", type=Path)
    parser.add_argument("--from-frozen", action="store_true",
                        help="materialize only approved public metadata from retained frozen candidates")
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--config", type=Path, required=True)
    parser.add_argument("--changelog", type=Path, required=True)
    parser.add_argument("--output-root", type=Path, default=Path("dist/qualified-release"))
    args = parser.parse_args()
    try:
        target = stage_qualified_release(
            repository=Path.cwd(), manifest_path=args.manifest, quick_run_id=args.quick_run_id,
            fabric_jar=args.fabric_jar, neoforge_jar=args.neoforge_jar,
            config_path=args.config, changelog_path=args.changelog, output_root=args.output_root,
            from_frozen=args.from_frozen,
        )
    except (OSError, ValueError, zipfile.BadZipFile, VerificationError, ReleaseEquivalenceError) as error:
        print(f"FAIL {error}")
        return 1
    print(f"PASS staged qualified release at {target}")
    print("No upload, token, host mutation, tag, or deployment was performed.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

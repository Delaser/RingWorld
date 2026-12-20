#!/usr/bin/env python3
"""Plan or execute the ordered manifest-selected RingWorld nightly matrix."""

from __future__ import annotations

import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import re
import sys
import time
from typing import Any, Mapping, Sequence

from qualification_host import filesystem_path as _filesystem_path, is_path_link
from minecraft_qualification_executor import (
    QualificationExecutionError, create_contained_directories, execute_command,
    new_run_id, write_terminal_report,
)
from minecraft_qualification_model import CommandRecord, PhaseName, QualificationPaths, Verdict
from run_gradle_production_lifecycle_qualification import (
    _source_world, _validate_source_version, _world_inventory, _world_observation,
)
from run_atlas_recovery_qualification import prepare_invocation
from run_minecraft_qualification import (
    ROOT, collect_source_provenance, load_manifest, validate_gradle_dependency_cache,
    validate_gradle_distribution_zip,
)


FIXTURES = (
    "creation-ui", "worldgen", "atlas-recovery", "atlas-ui", "multiplayer",
    "raid", "map-compass", "production-lifecycle", "curved-objects", "production-render",
)
SCRIPT_BY_FIXTURE = {
    "creation-ui": "run_gradle_creation_ui_qualification.py",
    "worldgen": "run_worldgen_qualification.py",
    "atlas-recovery": "run_atlas_recovery_qualification.py",
    "atlas-ui": "run_gradle_atlas_ui_qualification.py",
    "multiplayer": "run_gradle_multiplayer_qualification.py",
    "raid": "run_gradle_raid_qualification.py",
    "map-compass": "run_gradle_map_compass_qualification.py",
    "production-lifecycle": "run_gradle_production_lifecycle_qualification.py",
    "curved-objects": "run_gradle_curved_objects_qualification.py",
    "production-render": "run_gradle_production_render_qualification.py",
}
QUICK_FIXTURES = {"worldgen", "atlas-recovery", "multiplayer", "raid",
                  "production-lifecycle", "production-render"}
PRODUCTION_FIXTURES = {"production-lifecycle", "production-render"}
GRADLE_FIXTURES = {"creation-ui", "atlas-ui", "multiplayer", "raid", "map-compass",
                   "production-lifecycle", "curved-objects", "production-render"}
LOOM_SEED_FIXTURES = GRADLE_FIXTURES
EXACT_CANDIDATE_FIXTURES = {"worldgen", "atlas-recovery", "multiplayer", "raid",
                            "production-lifecycle", "production-render"}
DEFAULT_MULTIPLAYER_COOLDOWN_SECONDS = 120
MAXIMUM_MULTIPLAYER_COOLDOWN_SECONDS = 600
INFRASTRUCTURE_RETRY_LIMIT = 2
INFRASTRUCTURE_RETRY_COOLDOWN_SECONDS = 120
GRADLE_DOWNLOAD_FAILURE_REASON = "Gradle dependency download failed before fixture launch"
RETRYABLE_INFRASTRUCTURE_REASONS = frozenset({
    "timed out waiting for marker 'Done ('",
    GRADLE_DOWNLOAD_FAILURE_REASON,
})
GRADLE_DOWNLOAD_FAILURE_MARKERS = (
    "Failed to setup Minecraft, net.fabricmc.loom.util.download.DownloadException: Failed to download",
    "BUILD FAILED",
)
MAXIMUM_INFRASTRUCTURE_CLASSIFICATION_LOG_BYTES = 4 * 1024 * 1024
MAXIMUM_RETAINED_ARTIFACT_BYTES = 512 * 1024 * 1024
MAXIMUM_RETAINED_ARTIFACT_FILE_BYTES = 256 * 1024 * 1024
RETAINED_ARTIFACT_SUFFIXES = {".log", ".png"}
_RUN_ID = re.compile(r"^[0-9]{8}T[0-9]{6}Z-[0-9a-f]{12}$")
EVIDENCE_DIRECTORY = {
    "creation-ui": "01-creation-settings-ui",
    "worldgen": "02-worldgen-seam-structures",
    "atlas-recovery": "03-atlas-prewarm-recovery",
    "atlas-ui": "04-atlas-ui-revision",
    "multiplayer": "06-seam-gameplay-multiplayer",
    "raid": "07-raid-seam",
    "map-compass": "08-map-compass-reconnect",
    "curved-objects": "10-curved-objects",
    "production-lifecycle": "11-production-lifecycle",
    "production-render": "12-production-atlas-render",
}
WORLDGEN_SOURCE_WORLD_RELATIVE_PATH = Path(
    "nightly/02-worldgen-seam-structures/production/runtime/world")


class NightlyMatrixError(QualificationExecutionError):
    """The unattended nightly matrix could not produce trustworthy evidence."""


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(description=__doc__)
    result.add_argument("--quick-run-id", required=True)
    result.add_argument("--production-world", required=True)
    result.add_argument("--projection-camera-x", type=float)
    result.add_argument("--manifest", default="config/minecraft-version-matrix.json")
    result.add_argument("--cell", action="append", dest="cells")
    result.add_argument("--fixture", action="append", choices=FIXTURES, dest="fixtures")
    result.add_argument("--gradle-dependency-cache")
    result.add_argument("--gradle-distribution-zip")
    result.add_argument("--gradle-loom-cache")
    result.add_argument("--multiplayer-cooldown-seconds", type=int,
                        default=DEFAULT_MULTIPLAYER_COOLDOWN_SECONDS)
    result.add_argument("--resume-aggregate", action="append", default=[],
                        help="Immutable terminal/checkpoint from this exact source and quick run")
    result.add_argument("--retry-failed-fixtures", action="store_true",
                        help="Explicitly authorize one rerun of previously failed fixture keys")
    result.add_argument("--execute", action="store_true")
    return result


def _cells(manifest: Mapping[str, Any], selected: Sequence[str] | None) -> tuple[Mapping[str, Any], ...]:
    raw = manifest.get("cells")
    if not isinstance(raw, list):
        raise NightlyMatrixError("manifest has no cells")
    by_id = {cell.get("id"): cell for cell in raw if isinstance(cell, Mapping)}
    ids = tuple(selected) if selected else tuple(by_id)
    if len(ids) != len(set(ids)) or any(cell_id not in by_id for cell_id in ids):
        raise NightlyMatrixError("nightly matrix cell selection is invalid")
    return tuple(by_id[cell_id] for cell_id in ids)


def _selected_fixtures(selected: Sequence[str] | None) -> tuple[str, ...]:
    values = tuple(selected) if selected else FIXTURES
    if len(values) != len(set(values)):
        raise NightlyMatrixError("nightly matrix fixture selection contains duplicates")
    return tuple(fixture for fixture in FIXTURES if fixture in values)


def _terminal_markdown(cells: Sequence[str], verdict: str) -> str:
    """Describe the manifest-selected matrix without assuming a historic cell count."""
    count = len(cells)
    noun = "cell" if count == 1 else "cells"
    return (
        f"# RingWorld nightly matrix ({count} manifest-selected {noun})\n\n"
        f"Verdict: **{verdict}**\n\n"
        "Ordered isolated qualification only; no publication or deployment was performed.\n"
    )


def _optional_argument(arguments: argparse.Namespace, name: str, flag: str) -> tuple[str, ...]:
    value = getattr(arguments, name)
    return (flag, value) if value else ()


def _child_argv(root: Path, cell_id: str, fixture: str,
                arguments: argparse.Namespace, source: Path) -> tuple[str, ...]:
    command = [sys.executable, str(root / "scripts" / SCRIPT_BY_FIXTURE[fixture]),
               "--cell", cell_id, "--manifest", arguments.manifest]
    if fixture in QUICK_FIXTURES:
        command.extend(("--quick-run-id", arguments.quick_run_id))
    if fixture in PRODUCTION_FIXTURES:
        command.extend(("--source-world", str(source)))
    if fixture == "production-render" and getattr(arguments, "projection_camera_x", None) is not None:
        command.extend(("--projection-camera-x", str(arguments.projection_camera_x)))
    if fixture in GRADLE_FIXTURES:
        command.extend(_optional_argument(arguments, "gradle_dependency_cache",
                                          "--gradle-dependency-cache"))
        command.extend(_optional_argument(arguments, "gradle_distribution_zip",
                                          "--gradle-distribution-zip"))
    if fixture in LOOM_SEED_FIXTURES:
        command.extend(_optional_argument(arguments, "gradle_loom_cache", "--gradle-loom-cache"))
    if fixture == "multiplayer":
        command.extend(("--post-prepare-settle-seconds",
                        str(arguments.multiplayer_cooldown_seconds)))
    if fixture == "raid":
        command.extend(("--phase-settle-seconds",
                        str(arguments.multiplayer_cooldown_seconds)))
    return tuple(command)


def _last_json(path: Path) -> dict[str, Any]:
    if path.is_symlink() or not path.is_file():
        raise NightlyMatrixError("nightly child stdout log is missing")
    for line in reversed(path.read_text(encoding="utf-8", errors="replace").splitlines()):
        try:
            value = json.loads(line)
        except json.JSONDecodeError:
            continue
        if isinstance(value, dict):
            return value
    raise NightlyMatrixError("nightly child emitted no JSON result")


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def _child_cell_root(root: Path, cell: Mapping[str, Any],
                     payload: Mapping[str, Any]) -> Path:
    run_id = payload.get("run_id")
    qualification_root = (root / "dist/qualification").resolve(strict=False)
    if not isinstance(run_id, str) or not run_id:
        direct = payload.get("terminal_evidence")
        if not isinstance(direct, str) or not direct:
            raise NightlyMatrixError("nightly child result has no run ID")
        terminal = Path(direct).resolve(strict=False)
        if terminal.is_symlink() or not terminal.is_relative_to(qualification_root):
            raise NightlyMatrixError("nightly child terminal escapes qualification state")
        parts = terminal.relative_to(qualification_root).parts
        expected = ("ringworld", str(cell["minecraft"]["version"]),
                    str(cell["loader"]))
        if (len(parts) < 8 or parts[:3] != expected or parts[4] != str(cell["id"])
                or parts[5:7] != ("evidence", "nightly")):
            raise NightlyMatrixError("nightly child terminal path has invalid cell identity")
        run_id = parts[3]
    if _RUN_ID.fullmatch(run_id) is None:
        raise NightlyMatrixError("nightly child result has unsafe run ID")
    cell_root = (qualification_root / "ringworld" / str(cell["minecraft"]["version"])
                 / str(cell["loader"]) / run_id / str(cell["id"])).resolve(strict=False)
    if not cell_root.is_relative_to(qualification_root):
        raise NightlyMatrixError("nightly child state escapes qualification root")
    return cell_root


def _is_junction(entry: os.DirEntry) -> bool:
    # DirEntry already has the reparse tag on Windows with Python 3.12+.
    if os.name != "nt":
        return False
    if hasattr(entry, "is_junction"):
        return entry.is_junction()
    return not entry.is_symlink() and is_path_link(Path(entry.path))


def _delete_disposable_tree(path: Path) -> None:
    path = _filesystem_path(path)
    if is_path_link(path):
        if not path.is_symlink():
            raise NightlyMatrixError(f"refusing to traverse a directory junction: {path}")
        path.unlink()
        return
    if not path.exists():
        return
    if not path.is_dir():
        raise NightlyMatrixError(f"nightly disposable path is not a directory: {path}")
    with os.scandir(path) as entries:
        for entry in entries:
            child = Path(entry.path)
            if _is_junction(entry):
                raise NightlyMatrixError(f"refusing to traverse a directory junction: {child}")
            if entry.is_symlink():
                child.unlink()
            elif entry.is_dir(follow_symlinks=False):
                _delete_disposable_tree(child)
            else:
                child.unlink()
    path.rmdir()


def _worldgen_source_world(root: Path, cell: Mapping[str, Any],
                           payload: Mapping[str, Any]) -> Path:
    """Return the one verified worldgen world which survives successful cleanup."""
    cell_root = _child_cell_root(root, cell, payload)
    run_root = cell_root / "run"
    if is_path_link(run_root) or not run_root.is_dir():
        raise NightlyMatrixError("worldgen source runtime is missing or is a symlink")
    source = run_root
    for part in WORLDGEN_SOURCE_WORLD_RELATIVE_PATH.parts:
        source /= part
        if is_path_link(source) or not source.is_dir():
            raise NightlyMatrixError("worldgen source world is missing or is a symlink")
    resolved_run_root = run_root.resolve(strict=True)
    resolved_source = source.resolve(strict=True)
    if not resolved_source.is_relative_to(resolved_run_root):
        raise NightlyMatrixError("worldgen source world escapes disposable runtime")
    return source


def _delete_disposable_tree_preserving(path: Path, retained: Path) -> bool:
    """Delete a disposable tree except one already validated descendant.

    Returns whether *path* itself was removed.  Only ancestors of *retained*
    are left behind, so no logs, libraries, or other runtime state survives.
    """
    path, retained = _filesystem_path(path), _filesystem_path(retained)
    if path == retained:
        return False
    if is_path_link(path):
        if not path.is_symlink():
            raise NightlyMatrixError(f"refusing to traverse a directory junction: {path}")
        path.unlink()
        return True
    if not path.exists():
        return True
    if not path.is_dir():
        raise NightlyMatrixError(f"nightly disposable path is not a directory: {path}")
    for entry in os.scandir(path):
        child = Path(entry.path)
        if child == retained or retained.is_relative_to(child):
            _delete_disposable_tree_preserving(child, retained)
        elif _is_junction(entry):
            raise NightlyMatrixError(f"refusing to traverse a directory junction: {child}")
        elif entry.is_symlink():
            child.unlink()
        elif entry.is_dir(follow_symlinks=False):
            _delete_disposable_tree(child)
        else:
            child.unlink()
    if retained.is_relative_to(path):
        return False
    path.rmdir()
    return True


def _cleanup_disposable_child_state(root: Path, cell: Mapping[str, Any],
                                    payload: Mapping[str, Any], *,
                                    retain_worldgen_source: bool = False
                                    ) -> tuple[tuple[str, ...], str | None]:
    cell_root = _child_cell_root(root, cell, payload)
    if is_path_link(cell_root):
        raise NightlyMatrixError("nightly child cell root is a symlink")
    retained_source = (_worldgen_source_world(root, cell, payload)
                       if retain_worldgen_source else None)
    removed = []
    for name in ("gradle-home", "cache", "build", "run"):
        target = cell_root / name
        if target.exists() or target.is_symlink():
            if name == "run" and retained_source is not None:
                if _delete_disposable_tree_preserving(target, retained_source):
                    removed.append(str(target))
            else:
                _delete_disposable_tree(target)
                removed.append(str(target))
    return tuple(removed), str(retained_source) if retained_source is not None else None


def _cooldown(seconds: int, *, sleeper: Any = time.sleep) -> None:
    if not isinstance(seconds, int) or isinstance(seconds, bool) or not (
            0 <= seconds <= MAXIMUM_MULTIPLAYER_COOLDOWN_SECONDS):
        raise NightlyMatrixError("multiplayer cooldown is outside the bounded range")
    remaining = seconds
    while remaining:
        interval = min(5, remaining)
        sleeper(interval)
        remaining -= interval


def _retryable_infrastructure_failure(verdict: str | None, reason: Any,
                                      payload: Mapping[str, Any]) -> bool:
    """Return true only for a recognized failure before a fixture made any claim."""
    if (verdict != "FAIL" or not isinstance(reason, str)
            or reason not in RETRYABLE_INFRASTRUCTURE_REASONS):
        return False
    claims = payload.get("claims")
    if not isinstance(claims, Mapping) or not claims:
        return False
    if reason == GRADLE_DOWNLOAD_FAILURE_REASON:
        return (any(value is False for value in claims.values())
                and all(value is False or value is None for value in claims.values()))
    return all(value is False for value in claims.values())


def _classified_infrastructure_reason(reason: Any, payload: Mapping[str, Any],
                                      stderr_log: Path) -> Any:
    """Normalize one exact pre-launch Gradle download failure for bounded retry."""
    if reason in RETRYABLE_INFRASTRUCTURE_REASONS:
        return reason
    claims = payload.get("claims")
    if (reason != "EXIT_1" or not isinstance(claims, Mapping) or not claims
            or not any(value is False for value in claims.values())
            or any(value is not False and value is not None for value in claims.values())):
        return reason
    if stderr_log.is_symlink() or not stderr_log.is_file():
        return reason
    try:
        size = stderr_log.stat().st_size
    except OSError:
        return reason
    if size > MAXIMUM_INFRASTRUCTURE_CLASSIFICATION_LOG_BYTES:
        return reason
    try:
        text = stderr_log.read_text(encoding="utf-8", errors="replace")
    except OSError:
        return reason
    if all(marker in text for marker in GRADLE_DOWNLOAD_FAILURE_MARKERS):
        return GRADLE_DOWNLOAD_FAILURE_REASON
    return reason


def _schedule_infrastructure_retry(attempt_number: int, verdict: str | None,
                                   reason: Any, payload: Mapping[str, Any]) -> bool:
    return (1 <= attempt_number <= INFRASTRUCTURE_RETRY_LIMIT
            and _retryable_infrastructure_failure(verdict, reason, payload))


def _terminal_paths(root: Path, cell: Mapping[str, Any], fixture: str,
                    payload: Mapping[str, Any]) -> tuple[Path, ...]:
    direct = payload.get("terminal_evidence")
    if isinstance(direct, str) and direct:
        paths = (Path(direct),)
    else:
        run_id = payload.get("run_id")
        if not isinstance(run_id, str) or not run_id:
            raise NightlyMatrixError("nightly child result has no run ID or terminal path")
        base = (root / "dist/qualification/ringworld" / str(cell["minecraft"]["version"])
                / str(cell["loader"]) / run_id / str(cell["id"]) / "evidence/nightly")
        paths = (base / EVIDENCE_DIRECTORY[fixture] / "terminal.json",)
        if fixture == "atlas-ui":
            paths += (base / "05-client-handshake/terminal.json",)
    qualification_root = (root / "dist/qualification").resolve(strict=False)
    resolved = tuple(path.resolve(strict=False) for path in paths)
    if any(not path.is_relative_to(qualification_root) for path in resolved):
        raise NightlyMatrixError("nightly terminal evidence escapes qualification state")
    return resolved


def _verify_terminals(root: Path, cell: Mapping[str, Any], fixture: str,
                      payload: Mapping[str, Any], source_commit: str,
                      candidate_hash: str, quick_hash: str) -> tuple[dict[str, str], ...]:
    records = []
    for path in _terminal_paths(root, cell, fixture, payload):
        if path.is_symlink() or not path.is_file():
            raise NightlyMatrixError(f"nightly terminal evidence is missing: {path}")
        try:
            terminal = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as error:
            raise NightlyMatrixError("nightly terminal evidence is not valid JSON") from error
        terminal_cell = terminal.get("cell", terminal.get("cell_id"))
        if terminal.get("verdict") != "PASS" or terminal_cell != cell["id"]:
            raise NightlyMatrixError("nightly terminal verdict/cell identity is invalid")
        qualification = terminal.get("qualification")
        source = terminal.get("source")
        if isinstance(source, Mapping):
            recorded_commit = source.get("commit")
        elif isinstance(qualification, Mapping) and isinstance(
                qualification.get("executionSourceProvenance"), Mapping):
            recorded_commit = qualification["executionSourceProvenance"].get("commit")
        else:
            recorded_commit = None
        if recorded_commit != source_commit:
            raise NightlyMatrixError("nightly terminal source commit differs from coordinator")
        if fixture in EXACT_CANDIDATE_FIXTURES:
            if isinstance(qualification, Mapping):
                recorded_candidate = qualification.get("frozenCandidateSha256")
                recorded_quick = qualification.get("quickTerminalEvidenceSha256")
            else:
                frozen = terminal.get("frozen_candidate")
                quick = terminal.get("quick_evidence")
                recorded_candidate = frozen.get("sha256") if isinstance(frozen, Mapping) else None
                recorded_quick = quick.get("sha256") if isinstance(quick, Mapping) else None
            if recorded_candidate != candidate_hash or recorded_quick != quick_hash:
                raise NightlyMatrixError("nightly exact-candidate/quick identity is invalid")
        records.append({"path": str(path), "sha256": _sha256(path)})
    return tuple(records)


def _hash_bound_artifacts(value: Any) -> tuple[tuple[str, str], ...]:
    records: list[tuple[str, str]] = []
    if isinstance(value, Mapping):
        path, digest = value.get("path"), value.get("sha256")
        if isinstance(path, str) and isinstance(digest, str):
            records.append((path, digest))
        for child in value.values():
            records.extend(_hash_bound_artifacts(child))
    elif isinstance(value, (list, tuple)):
        for child in value:
            records.extend(_hash_bound_artifacts(child))
    return tuple(records)


def _retain_terminal_artifacts(root: Path, cell: Mapping[str, Any],
                               payload: Mapping[str, Any],
                               terminals: Sequence[Mapping[str, str]]) -> tuple[dict[str, Any], ...]:
    """Retain hash-bound captures/logs before the disposable run tree is removed."""
    cell_root = _child_cell_root(root, cell, payload)
    run_root = (cell_root / "run").resolve(strict=False)
    retained_root = cell_root / "evidence/retained-artifacts"
    records: list[dict[str, Any]] = []
    seen: set[tuple[str, str]] = set()
    total = 0
    for terminal_record in terminals:
        terminal_path = Path(str(terminal_record["path"]))
        terminal = json.loads(terminal_path.read_text(encoding="utf-8"))
        for raw_path, expected_hash in _hash_bound_artifacts(terminal):
            key = (raw_path, expected_hash)
            if key in seen:
                continue
            seen.add(key)
            source = Path(raw_path).resolve(strict=False)
            if not source.is_relative_to(run_root) or source.suffix.lower() not in RETAINED_ARTIFACT_SUFFIXES:
                continue
            if is_path_link(source) or not source.is_file():
                raise NightlyMatrixError(f"hash-bound runtime artifact is missing: {source}")
            size = source.stat().st_size
            if size > MAXIMUM_RETAINED_ARTIFACT_FILE_BYTES \
                    or total + size > MAXIMUM_RETAINED_ARTIFACT_BYTES:
                raise NightlyMatrixError("hash-bound runtime artifacts exceed retention bound")
            actual_hash = _sha256(source)
            if actual_hash != expected_hash:
                raise NightlyMatrixError("hash-bound runtime artifact digest is invalid")
            retained_root.mkdir(parents=True, exist_ok=True)
            # A full creation UI name plus its digest exceeded MAX_PATH on
            # Windows. Keep the original path in every evidence record while
            # sharing a hash-verified file for identical captures.
            target = retained_root / f"{expected_hash}{source.suffix.lower()}"
            if target.exists() or target.is_symlink():
                if target.is_symlink() or not target.is_file() or _sha256(target) != expected_hash:
                    raise NightlyMatrixError("retained runtime artifact destination is invalid")
            else:
                with source.open("rb") as incoming, target.open("xb") as outgoing:
                    for block in iter(lambda: incoming.read(1024 * 1024), b""):
                        outgoing.write(block)
            records.append({
                "source_path": str(source), "retained_path": str(target),
                "sha256": expected_hash, "bytes": size,
            })
            total += size
    return tuple(records)


def plan(arguments: argparse.Namespace, *, repository_root: Path = ROOT) -> dict[str, Any]:
    root = repository_root.resolve(strict=False)
    manifest_path = (root / arguments.manifest).resolve(strict=False)
    manifest = load_manifest(manifest_path)
    cells = _cells(manifest, arguments.cells)
    fixtures = _selected_fixtures(arguments.fixtures)
    source = _source_world(arguments.production_world)
    source_root = (root / "dist/qualification").resolve(strict=False)
    if not source.is_relative_to(source_root):
        raise NightlyMatrixError("coordinator production world must be below dist/qualification")
    observation = _world_observation(source)
    inventory = _world_inventory(source)
    _cooldown(arguments.multiplayer_cooldown_seconds, sleeper=lambda _seconds: None)
    _cooldown(INFRASTRUCTURE_RETRY_COOLDOWN_SECONDS, sleeper=lambda _seconds: None)
    for cell in cells:
        _validate_source_version(observation.get("minecraft_version"),
                                 str(cell["minecraft"]["version"]))
    commands = [
        {"cell": cell["id"], "fixture": fixture,
         "argv": list(_child_argv(root, str(cell["id"]), fixture, arguments, source))}
        for cell in cells for fixture in fixtures
    ]
    complete = len(cells) == len(manifest["cells"]) and fixtures == FIXTURES
    planned = {
        "format": 2, "manifest_sha256": _sha256(manifest_path),
        "mode": "EXECUTE" if arguments.execute else "DRY_RUN",
        "quick_run_id": arguments.quick_run_id, "cells": [cell["id"] for cell in cells],
        "fixtures": list(fixtures), "complete_matrix_selection": complete,
        "multiplayer_cooldown_seconds": arguments.multiplayer_cooldown_seconds,
        "infrastructure_retry_limit": INFRASTRUCTURE_RETRY_LIMIT,
        "infrastructure_retry_cooldown_seconds": INFRASTRUCTURE_RETRY_COOLDOWN_SECONDS,
        "retryable_infrastructure_reasons": sorted(RETRYABLE_INFRASTRUCTURE_REASONS),
        "production_world": {"path": str(source), "inventory": inventory, **observation},
        "commands": commands,
    }

    reports = getattr(arguments, "resume_aggregate", ())
    if reports:
        # Dry runs must show the same exact-key selection as execution.
        source = collect_source_provenance(root, manifest_path)
        expected = _expected_identities(root, manifest_path, arguments, planned["cells"], source=source)
        selection = _resume_selection(root, manifest, manifest_path, arguments, planned, source.commit, expected)
        pending = {tuple(key) for key in selection["pending"]}
        planned["commands"] = [c for c in planned["commands"] if (c["cell"], c["fixture"]) in pending]
        planned["resume_preview"] = selection
    return planned


def _expected_identities(root, manifest_path, arguments, cells, *, source=None):
    expected = {}
    for cell_id in cells:
        prepared = prepare_invocation(repository_root=root, manifest_path=manifest_path,
                cell_id=str(cell_id), quick_run_id=arguments.quick_run_id, run_id=new_run_id())
        if source is not None:
            # Fresh release runs need the same quick-to-source binding as a
            # resume. A correct JAR hash alone can still identify an older build.
            from review_composite_nightly_evidence import _load
            quick = _load(prepared.quick_terminal_evidence.path).get("provenance")
            if not isinstance(quick, Mapping):
                raise NightlyMatrixError(f"{cell_id} quick candidate is missing provenance")
            for field in ("commit", "manifest_sha256"):
                if (quick.get(field) != getattr(source, field)
                        or prepared.source_provenance.get(field) != getattr(source, field)):
                    raise NightlyMatrixError(f"{cell_id} quick candidate has a different {field}")
        expected[str(cell_id)] = {
            "frozen_candidate_sha256": prepared.candidate.sha256,
            "quick_terminal_sha256": prepared.quick_terminal_evidence.sha256}
    return expected


def _resume_selection(root, manifest, manifest_path, arguments, planned, commit, expected):
    from minecraft_nightly_resume import select_resume
    return select_resume(root=root, manifest=manifest, manifest_sha256=_sha256(manifest_path),
            quick_run_id=arguments.quick_run_id, source_commit=commit,
            production_inventory=planned["production_world"]["inventory"],
            reports=[Path(p) for p in getattr(arguments, "resume_aggregate", ())],
            expected=expected, fixtures=planned["fixtures"],
            retry_failed=getattr(arguments, "retry_failed_fixtures", False))


def execute(arguments: argparse.Namespace, planned: Mapping[str, Any], *,
            repository_root: Path = ROOT) -> dict[str, Any]:
    root = repository_root.resolve(strict=False)
    manifest_path = (root / arguments.manifest).resolve(strict=False)
    provenance = collect_source_provenance(root, manifest_path)
    validate_gradle_dependency_cache(
        Path(arguments.gradle_dependency_cache) if arguments.gradle_dependency_cache else None, root)
    validate_gradle_distribution_zip(
        Path(arguments.gradle_distribution_zip) if arguments.gradle_distribution_zip else None, root)
    run_id = new_run_id()
    manifest = load_manifest(manifest_path)
    by_id = {cell["id"]: cell for cell in manifest["cells"]}
    reports = getattr(arguments, "resume_aggregate", ())
    release = planned["complete_matrix_selection"] and manifest.get("schema_version") == 2
    if release and planned["manifest_sha256"] != provenance.manifest_sha256:
        raise NightlyMatrixError("release manifest changed after planning")
    expected = _expected_identities(root, manifest_path, arguments, planned["cells"],
                                    source=provenance if reports or release else None)
    resume = (_resume_selection(root, manifest, manifest_path, arguments, planned, provenance.commit, expected)
              if reports else None)
    if resume is not None and planned.get("resume_preview") is not None:
        if resume != planned["resume_preview"]:
            raise NightlyMatrixError("resume evidence changed after planning")
    results: list[dict[str, Any]] = [] if resume is None else [*resume["preserved"], *resume["blocked"]]
    pending = None if resume is None else {tuple(key) for key in resume["pending"]}
    ordinal = 1
    for item in planned["commands"]:
        cell_id, fixture = str(item["cell"]), str(item["fixture"])
        if pending is not None and (cell_id, fixture) not in pending:
            continue
        paths = QualificationPaths.from_cell(root, by_id[cell_id], run_id)
        create_contained_directories(paths)
        cooldown_seconds = (int(planned["multiplayer_cooldown_seconds"])
                            if fixture in {"multiplayer", "raid"} else 0)
        timeout = 7_500 if fixture == "production-render" else 3_900
        record = CommandRecord(PhaseName.INPUT_PLAN, tuple(item["argv"]), root, (), timeout)
        attempts: list[dict[str, Any]] = []
        for attempt_number in range(1, INFRASTRUCTURE_RETRY_LIMIT + 2):
            child = execute_command(record, paths, ordinal=ordinal)
            ordinal += 1
            try:
                payload = _last_json(Path(child.stdout_log))
            except NightlyMatrixError as error:
                payload = {}
                if child.verdict is Verdict.PASS:
                    child_reason = str(error)
                else:
                    child_reason = child.reason
            else:
                child_reason = child.reason or payload.get("reason")
            child_reason = _classified_infrastructure_reason(
                child_reason, payload, Path(child.stderr_log))
            verdict = payload.get("verdict") if child.verdict is Verdict.PASS else "FAIL"
            terminals: tuple[dict[str, str], ...] = ()
            retained_artifacts: tuple[dict[str, Any], ...] = ()
            retention_failed = False
            if verdict == "PASS":
                try:
                    identity = expected[cell_id]
                    terminals = _verify_terminals(
                        root, by_id[cell_id], fixture, payload, provenance.commit,
                        identity["frozen_candidate_sha256"], identity["quick_terminal_sha256"])
                    retained_artifacts = _retain_terminal_artifacts(
                        root, by_id[cell_id], payload, terminals)
                except (NightlyMatrixError, OSError) as error:
                    # Preserve the original evidence and checkpoint the failure.
                    retention_failed = True
                    verdict, child_reason = "FAIL", str(error)
            removed: tuple[str, ...] = ()
            retained_source_world: str | None = None
            if not retention_failed and (payload.get("run_id") or payload.get("terminal_evidence")):
                try:
                    removed, retained_source_world = _cleanup_disposable_child_state(
                        root, by_id[cell_id], payload,
                        retain_worldgen_source=(fixture == "worldgen" and verdict == "PASS"))
                except (NightlyMatrixError, OSError) as error:
                    verdict, child_reason = "FAIL", f"disposable child cleanup failed: {error}"
            retryable = _retryable_infrastructure_failure(verdict, child_reason, payload)
            retry_scheduled = _schedule_infrastructure_retry(
                attempt_number, verdict, child_reason, payload)
            attempts.append({
                "attempt": attempt_number, "verdict": verdict or "FAIL",
                "reason": child_reason,
                "retryable_infrastructure_failure": retryable,
                "retry_scheduled": retry_scheduled,
                "child_result_reference": {
                    "run_id": payload.get("run_id"),
                    "terminal_evidence": payload.get("terminal_evidence"),
                },
                "terminal_evidence": list(terminals),
                "retained_artifacts": list(retained_artifacts),
                "retained_source_world": retained_source_world,
                "discarded_disposable_paths": list(removed),
                "command": {"argv": list(child.argv), "exit_code": child.return_code,
                            "started_at": child.started_at_utc,
                            "elapsed_seconds": child.elapsed_seconds,
                            "stdout": child.stdout_log, "stderr": child.stderr_log},
            })
            if not retry_scheduled:
                break
            _cooldown(INFRASTRUCTURE_RETRY_COOLDOWN_SECONDS)
        results.append({
            "cell": cell_id, "fixture": fixture, "verdict": verdict or "FAIL",
            "reason": child_reason, "child": payload,
            "expected_identity": expected[cell_id], "terminal_evidence": terminals,
            "retained_artifacts": list(retained_artifacts),
            "retained_source_world": retained_source_world,
            "discarded_disposable_paths": list(removed),
            "attempt_count": len(attempts),
            "infrastructure_retry_count": len(attempts) - 1,
            "attempts": attempts,
            "pre_fixture_cooldown_seconds": 0,
            "post_prepare_settle_seconds": (cooldown_seconds
                                             if fixture == "multiplayer" else 0),
            "phase_settle_seconds": cooldown_seconds if fixture == "raid" else 0,
            "command": {"argv": list(child.argv), "exit_code": child.return_code,
                        "started_at": child.started_at_utc, "elapsed_seconds": child.elapsed_seconds,
                        "stdout": child.stdout_log, "stderr": child.stderr_log},
        })
        # An independent fixture failure must not discard the rest of this
        # matrix. Each child has its own runtime, world and evidence directory.
        # Preserve an immutable checkpoint after every result, so an interrupted
        # coordinator still leaves reviewable evidence for completed fixtures.
        checkpoint = {
            **planned, "mode": "EXECUTED", "run_id": run_id,
            "started_source_commit": provenance.commit,
            "completed_at": datetime.now(timezone.utc).isoformat(),
            "verdict": "INCOMPLETE", "results": list(results),
            "resume": resume, "monolithic_pass": False,
        }
        write_terminal_report(
            root / "dist/qualification/nightly-matrix" / run_id, checkpoint,
            _terminal_markdown(planned["cells"], "INCOMPLETE"),
            stem=f"checkpoint-{len(results):04d}",
        )
    keys = [(item["cell"], item["fixture"]) for item in results]
    expected_keys = {(cell, fixture) for cell in planned["cells"]
                     for fixture in planned.get("fixtures", {item["fixture"] for item in results})}
    complete_results = len(keys) == len(set(keys)) and set(keys) == expected_keys
    all_pass = complete_results and all(item["verdict"] == "PASS" for item in results)
    verdict = "PASS" if all_pass and planned["complete_matrix_selection"] else (
        "INCOMPLETE" if all_pass else "FAIL")
    if resume is not None and verdict == "PASS":
        verdict = "COMPOSITE_COVERAGE_REVIEWED"
    report = {
        **planned, "mode": "EXECUTED", "run_id": run_id,
        "started_source_commit": provenance.commit,
        "completed_at": datetime.now(timezone.utc).isoformat(),
        "verdict": verdict, "results": results, "resume": resume,
        "monolithic_pass": verdict == "PASS" and resume is None,
    }
    from minecraft_qualification_timing import summary, markdown as timing_markdown
    timings = summary(results, root)
    report["timing_summary"] = timings
    evidence = root / "dist/qualification/nightly-matrix" / run_id
    write_terminal_report(evidence, timings, timing_markdown(timings), stem="timing")
    write_terminal_report(
        evidence, report,
        _terminal_markdown(planned["cells"], verdict),
        stem="terminal",
    )
    return report


def main(argv: Sequence[str] | None = None) -> int:
    arguments = parser().parse_args(argv)
    try:
        planned = plan(arguments)
        result = execute(arguments, planned) if arguments.execute else planned
    except (QualificationExecutionError, OSError, ValueError) as error:
        print(f"nightly matrix rejected: {error}", file=sys.stderr)
        return 2
    print(json.dumps(result, sort_keys=True))
    if not arguments.execute:
        return 0
    return 0 if result["verdict"] in {"PASS", "COMPOSITE_COVERAGE_REVIEWED"} else 1


if __name__ == "__main__":
    raise SystemExit(main())

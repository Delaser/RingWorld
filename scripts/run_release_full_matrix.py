#!/usr/bin/env python3
"""Run all four full qualification groups serially, retaining every failure.

No publication, source edits, quick rebuilding, parallel clients or automatic
assertion waivers. A failed group does not prevent the other groups from running.
"""
from __future__ import annotations
import argparse
import json
from typing import Callable

from minecraft_qualification_executor import new_run_id, write_terminal_report
import run_minecraft_nightly_matrix as nightly

GROUPS = (
    ('26.1.x', 'config/minecraft-version-matrix.json', 'quick_26_1'),
    ('26.2', 'config/minecraft-version-matrix-26.2.json', 'quick_26_2'),
    ('26.3', 'config/minecraft-version-matrix-26.3.json', 'quick_26_3'),
    ('26.4', 'config/minecraft-version-matrix-26.4.json', 'quick_26_4'),
)


def label_option(name: str) -> str:
    return name.removeprefix('quick_').replace('_', '-')


def parser() -> argparse.ArgumentParser:
    result = argparse.ArgumentParser(description=__doc__)
    for _, _, name in GROUPS:
        result.add_argument('--' + name.replace('_', '-'), required=True)
        result.add_argument('--resume-' + label_option(name), action='append', default=[])
    result.add_argument('--retry-failed-fixtures', action='store_true')
    result.add_argument('--production-world', required=True)
    for option in ('gradle-dependency-cache', 'gradle-distribution-zip', 'gradle-loom-cache'):
        result.add_argument('--' + option)
    result.add_argument('--execute', action='store_true')
    return result


def run_group(arguments: argparse.Namespace, manifest: str, quick_id: str) -> dict:
    child = nightly.parser().parse_args([
        '--manifest', manifest, '--quick-run-id', quick_id,
        '--production-world', arguments.production_world,
        *(['--execute'] if arguments.execute else []),
        *(['--retry-failed-fixtures'] if getattr(arguments, 'retry_failed_fixtures', False) else []),
        *[value for _, group_manifest, name in GROUPS if group_manifest == manifest
          for path in getattr(arguments, 'resume_' + label_option(name).replace('-', '_'), [])
          for value in ('--resume-aggregate', path)],
        *[value for name in ('gradle_dependency_cache', 'gradle_distribution_zip', 'gradle_loom_cache')
          if getattr(arguments, name, None) for value in ('--' + name.replace('_', '-'), getattr(arguments, name))],
    ])
    planned = nightly.plan(child)
    if not arguments.execute:
        return planned
    report = nightly.execute(child, planned)
    if report.get('verdict') in {'PASS', 'COMPOSITE_COVERAGE_REVIEWED'}:
        # A resumed plan only launches pending commands, but its final report
        # must account for every key, including every retained pass.
        expected = {(cell, fixture) for cell in planned['cells'] for fixture in nightly.FIXTURES}
        results = report.get('results', [])
        if not isinstance(results, list) or not all(isinstance(row, dict) for row in results):
            raise nightly.NightlyMatrixError(f'Malformed release results for {manifest}')
        actual = {(row.get('cell'), row.get('fixture')) for row in results
                  if row.get('verdict') == 'PASS'
                  and isinstance(row.get('cell'), str) and isinstance(row.get('fixture'), str)}
        if (not planned.get('complete_matrix_selection') or not expected
                or len(results) != len(expected) or actual != expected
                or report.get('quick_run_id') != quick_id
                or report.get('manifest_sha256') != planned['manifest_sha256']):
            raise nightly.NightlyMatrixError(f'Incomplete or mismatched release coverage for {manifest}')
    return report


def run_groups(arguments: argparse.Namespace, *, executor: Callable = run_group,
               checkpoint: Callable | None = None) -> dict:
    results = []
    for label, manifest, quick in GROUPS:
        try:
            report = executor(arguments, manifest, getattr(arguments, quick))
            results.append({'group': label, 'report': report, 'verdict': report.get('verdict', 'INCOMPLETE')})
        except (nightly.QualificationExecutionError, OSError, ValueError) as error:
            results.append({'group': label, 'verdict': 'FAIL', 'reason': str(error)})
        if checkpoint is not None:
            checkpoint({'format': 1, 'mode': 'EXECUTED', 'verdict': 'INCOMPLETE',
                        'groups': list(results)}, len(results))
    commits = [r['report'].get('started_source_commit') for r in results if 'report' in r]
    same_source = (len(commits) == len(GROUPS) and isinstance(commits[0], str)
                   and bool(commits[0].strip()) and all(c == commits[0] for c in commits))
    covered = all(r['verdict'] in {'PASS', 'COMPOSITE_COVERAGE_REVIEWED'} for r in results)
    composite = any(r['verdict'] == 'COMPOSITE_COVERAGE_REVIEWED' for r in results)
    verdict = ('COMPOSITE_COVERAGE_REVIEWED' if composite else 'PASS') if arguments.execute and same_source and covered else ('FAIL' if arguments.execute else 'INCOMPLETE')
    timing_groups = [{'group': row['group'], 'timing': row.get('report', {}).get('timing_summary')}
                     for row in results]
    return {'timing_groups': timing_groups, 'format': 2, 'mode': 'EXECUTED' if arguments.execute else 'DRY_RUN',
            'verdict': verdict, 'monolithic_pass': verdict == 'PASS', 'groups': results}


def release_identity() -> str:
    """Check all manifest identities before launching the first full fixture."""
    from minecraft_support_contract import contract_from_manifest
    versions = set()
    for group, path, _ in GROUPS:
        contract = contract_from_manifest(nightly.load_manifest(nightly.ROOT / path))
        if contract.group != group or contract.candidate_version is None:
            raise nightly.NightlyMatrixError(f"{path} requires a pinned candidate for {group}")
        versions.add(contract.candidate_version)
    if len(versions) != 1:
        raise nightly.NightlyMatrixError("release manifests disagree on candidate_version")
    return versions.pop()


def main() -> int:
    arguments = parser().parse_args()
    try:
        version = release_identity()
    except (nightly.QualificationExecutionError, OSError, ValueError) as error:
        print(json.dumps({"verdict": "FAIL", "reason": str(error)}))
        return 2
    run_id = new_run_id()
    evidence = nightly.ROOT / 'dist/qualification/release-full' / run_id

    def checkpoint(report: dict, count: int) -> None:
        write_terminal_report(evidence, {**report, 'run_id': run_id},
                              '# Full release matrix\n\nVerdict: INCOMPLETE\n',
                              stem=f'checkpoint-{count:02d}')

    result = run_groups(arguments, checkpoint=checkpoint if arguments.execute else None)
    result["candidate_version"] = version
    if arguments.execute:
        result['run_id'] = run_id
        from minecraft_qualification_timing import markdown
        timings = [row['timing'] for row in result['timing_groups'] if row['timing'] is not None]
        combined = {'format': 1, 'fixtures': [row for timing in timings for row in timing['fixtures']],
                    'limitations': ['Group timings are descriptive; missing groups have no measured timing.'],
                    'groups': result['timing_groups']}
        write_terminal_report(evidence, combined, markdown(combined), stem='timing')
        write_terminal_report(evidence,
                              result, '# Full release matrix\n\nVerdict: ' + result['verdict'] + '\n')
    print(json.dumps(result, sort_keys=True))
    if not arguments.execute:
        return int(any(row['verdict'] == 'FAIL' for row in result['groups']))
    return 0 if result['verdict'] in {'PASS', 'COMPOSITE_COVERAGE_REVIEWED'} else 1


if __name__ == '__main__':
    raise SystemExit(main())

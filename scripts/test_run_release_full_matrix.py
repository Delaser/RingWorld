"""A failed stage must leave all remaining release groups runnable."""
import argparse
import unittest
from unittest.mock import patch
from run_release_full_matrix import GROUPS, nightly, parser, run_groups, release_identity


class ReleaseFullMatrixTest(unittest.TestCase):
    def test_all_groups_must_specify_a_single_pinned_candidate(self):
        self.assertEqual("1.6.0", release_identity())
        manifests = [nightly.load_manifest(nightly.ROOT / path) for _, path, _ in GROUPS]
        manifests[-1]["candidate_version"] = "1.5.0"
        with patch.object(nightly, "load_manifest", side_effect=manifests), self.assertRaisesRegex(
                nightly.NightlyMatrixError, "disagree"):
            release_identity()
        manifests[-1].pop("candidate_version")
        manifests[-1]["schema_version"] = 1
        with patch.object(nightly, "load_manifest", side_effect=manifests), self.assertRaisesRegex(
                nightly.NightlyMatrixError, "pinned"):
            release_identity()

    def test_failed_group_does_not_skip_remaining_groups_or_become_pass(self):
        calls = []
        def execute(arguments, manifest, quick):
            calls.append(quick)
            if quick == 'first':
                raise OSError('host unavailable for this group')
            return {'verdict': 'PASS', 'run_id': quick, 'started_source_commit': 'same-source'}
        arguments = argparse.Namespace(execute=True, quick_26_1='first', quick_26_2='second', quick_26_3='third', quick_26_4='fourth')
        result = run_groups(arguments, executor=execute)
        self.assertEqual(['first', 'second', 'third', 'fourth'], calls)
        self.assertEqual(['FAIL', 'PASS', 'PASS', 'PASS'], [r['verdict'] for r in result['groups']])
        self.assertEqual('FAIL', result['verdict'])

    def test_dry_run_never_qualifies_and_full_pass_requires_every_group(self):
        arguments = argparse.Namespace(execute=False, quick_26_1='a', quick_26_2='b', quick_26_3='c', quick_26_4='d')
        self.assertEqual('INCOMPLETE', run_groups(arguments, executor=lambda *a: {'verdict': 'PASS'})['verdict'])
        arguments.execute = True
        self.assertEqual('PASS', run_groups(arguments, executor=lambda *a: {
            'verdict': 'PASS', 'started_source_commit': 'same-source'})['verdict'])
        self.assertEqual('FAIL', run_groups(arguments, executor=lambda *a: {'verdict': 'INCOMPLETE'})['verdict'])

    def test_missing_or_mixed_source_never_qualifies(self):
        arguments = argparse.Namespace(execute=True, quick_26_1='a', quick_26_2='b', quick_26_3='c', quick_26_4='d')
        for executor in (lambda *a: {'verdict': 'PASS'},
                         lambda arguments, manifest, quick: {
                             'verdict': 'PASS', 'started_source_commit': quick}):
            self.assertEqual('FAIL', run_groups(arguments, executor=executor)['verdict'])

    def test_every_group_checkpoints_without_claiming_pass(self):
        arguments = argparse.Namespace(execute=True, quick_26_1='a', quick_26_2='b', quick_26_3='c', quick_26_4='d')
        checkpoints = []
        def execute(*args):
            raise ValueError('invalid preparation input')
        result = run_groups(arguments, executor=execute,
                            checkpoint=lambda report, count: checkpoints.append((report, count)))
        self.assertEqual([1, 2, 3, 4], [count for _, count in checkpoints])
        self.assertTrue(all(report['verdict'] == 'INCOMPLETE' for report, _ in checkpoints))
        self.assertEqual([1, 2, 3, 4], [len(report['groups']) for report, _ in checkpoints])
        self.assertEqual('FAIL', result['verdict'])

    def test_resumed_coverage_remains_composite_not_monolithic(self):
        arguments = argparse.Namespace(execute=True, quick_26_1='a', quick_26_2='b', quick_26_3='c', quick_26_4='d')
        result = run_groups(arguments, executor=lambda args, manifest, quick: {
            'verdict': 'COMPOSITE_COVERAGE_REVIEWED' if quick == 'a' else 'PASS',
            'started_source_commit': 'same-source'})
        self.assertEqual('COMPOSITE_COVERAGE_REVIEWED', result['verdict'])
        self.assertFalse(result['monolithic_pass'])

    def test_all_supported_manifests_have_distinct_quick_and_resume_inputs(self):
        required = sorted((nightly.ROOT / 'config').glob('minecraft-version-matrix*.json'))
        self.assertEqual(required, sorted(nightly.ROOT / path for _, path, _ in GROUPS))
        args = parser().parse_args([
            '--quick-26-1', 'one', '--quick-26-2', 'two', '--quick-26-3', 'three',
            '--quick-26-4', 'four', '--production-world', 'source',
            '--resume-26-3', 'old', '--resume-26-4', 'first', '--resume-26-4', 'second',
            '--retry-failed-fixtures'])
        seen = []

        def plan(child):
            manifest = nightly.load_manifest(nightly.ROOT / child.manifest)
            seen.append((child.quick_run_id, child.resume_aggregate or [],
                         len(manifest['cells']) * len(nightly.FIXTURES)))
            self.assertTrue(child.retry_failed_fixtures)
            return {}

        with patch.object(nightly, 'plan', side_effect=plan), patch.object(nightly, 'execute') as execute:
            self.assertEqual('INCOMPLETE', run_groups(args)['verdict'])
            execute.assert_not_called()
        self.assertEqual([('one', [], 60), ('two', [], 20), ('three', ['old'], 20),
                          ('four', ['first', 'second'], 20)], seen)

    def test_last_group_cannot_claim_pass_with_a_missing_or_misbound_fixture(self):
        args = parser().parse_args([
            '--quick-26-1', 'one', '--quick-26-2', 'two', '--quick-26-3', 'three',
            '--quick-26-4', 'four', '--production-world', 'source', '--execute'])

        def plan(child):
            return {'cells': [c['id'] for c in nightly.load_manifest(nightly.ROOT / child.manifest)['cells']],
                    'manifest_sha256': child.manifest, 'complete_matrix_selection': True}

        def execute(child, planned):
            results = [{'cell': c, 'fixture': f, 'verdict': 'PASS'}
                       for c in planned['cells'] for f in nightly.FIXTURES]
            report = dict(planned, results=results, verdict='PASS', started_source_commit='same',
                          quick_run_id=child.quick_run_id)
            if child.quick_run_id == 'four':
                if fault == 'missing':
                    results.pop()
                elif fault == 'malformed':
                    results[-1] = None
                elif fault == 'duplicate':
                    results[-1] = results[0]
                elif fault == 'failed':
                    results[-1]['verdict'] = 'FAIL'
                elif fault:
                    report[fault] = 'wrong'
            return report

        with patch.object(nightly, 'plan', side_effect=plan), patch.object(nightly, 'execute', side_effect=execute):
            for fault in (None, 'missing', 'malformed', 'duplicate', 'failed', 'manifest_sha256', 'quick_run_id',
                          'started_source_commit'):
                with self.subTest(fault=fault):
                    result = run_groups(args)
                    self.assertEqual('FAIL' if fault else 'PASS', result['verdict'])

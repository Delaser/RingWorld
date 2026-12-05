import unittest
from pathlib import Path
import tempfile
from unittest.mock import Mock, patch

from scripts.mute_backport_test_client import mute_test_client
from scripts.run_backport_client_diagnostics import verify_lifecycle_disk, cases, required_native_captures, build_identity_arguments, normalize_profile_options, validate_cache_observations, wait_for_native_exit, validate_cloud_cameras


class BackportClientRecipeTests(unittest.TestCase):
    def test_lifecycle_retains_both_images_and_requires_each_to_be_complete(self):
        recipe = next(case for case in cases() if case.name == 'production-lifecycle')
        self.assertEqual('true', recipe.properties['productionLifecycleDiskEvidence'])
        for incomplete in ('first-disconnect', 'stopped', None):
            with self.subTest(incomplete=incomplete), tempfile.TemporaryDirectory() as temp:
                runtime = Path(temp)
                evidence = runtime / 'evidence/production-lifecycle'
                source = runtime / 'saves/Input/data/ringworld'
                for directory, label in ((evidence / 'first-disconnect', 'first-disconnect'), (source, 'stopped')):
                    directory.mkdir(parents=True)
                    (directory / 'settings.dat').write_text('settings')
                    (directory / 'terrain-atlas.rwat.gz').write_text(label)
                def verify(settings, atlas, *, require_complete, include_content_identity):
                    self.assertTrue(require_complete and include_content_identity)
                    self.assertEqual('settings', settings.read_text())
                    self.assertEqual(atlas.parent.name, atlas.read_text())
                    if atlas.read_text() == incomplete:
                        raise ValueError('incomplete')
                    return dict(worldHash='10', cells=256, layoutFingerprint='5', revision=1)
                if incomplete:
                    with self.assertRaisesRegex(ValueError, 'incomplete'):
                        verify_lifecycle_disk(runtime, 'Input', verify)
                else:
                    self.assertEqual({'first-disconnect', 'stopped'}, set(verify_lifecycle_disk(runtime, 'Input', verify)))
                for stage in ('first-disconnect', 'stopped'):
                    self.assertEqual(stage, (evidence / stage / 'terrain-atlas.rwat.gz').read_text())

    def test_streaming_native_and_verifier_share_fabulous_policy(self):
        recipe = next(case for case in cases() if case.name == 'streaming')
        self.assertEqual('fabulous', recipe.properties['projectionGraphicsMode'])
        self.assertEqual(recipe.properties['projectionGraphicsMode'], recipe.gradle_properties['ProjectionGraphicsMode'])

    def test_cloud_camera_proof_rejects_occluded_or_displaced_native_views(self):
        lines = []
        for stage in range(6):
            height = 104 + (-16, 2, 16)[stage % 3]
            lines.append(f'[cloud-camera] stage={stage} mode={"FANCY" if stage < 3 else "FAST"} base=104 x=512.5 eyeY={height} z=0.5 expectedEyeY={height} serverVolumeClear=true clientEyeAir=true clientVolumeClear=true flying=true')
        valid = '\n'.join(lines)
        self.assertEqual(6, len(validate_cloud_cameras(valid)))
        for wrong in [valid.replace('clientEyeAir=true', 'clientEyeAir=false', 1),
                      valid.replace('eyeY=88 ', 'eyeY=88.2 ', 1),
                      valid.replace('mode=FAST', 'mode=FANCY', 1),
                      valid.replace('x=512.5', 'x=528.5', 1),
                      valid.replace('eyeY=88 ', 'eyeY=NaN ', 1), '\n'.join(lines[:-1])]:
            with self.assertRaises(RuntimeError): validate_cloud_cameras(wrong)

    def test_dead_capture_player_fails_immediately_without_waiting_for_exit(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'process.log'
            path.write_text('[projection-capture] result=false: capture player died before completion\n')
            process = Mock(); process.poll.return_value = None
            with patch('scripts.run_backport_client_diagnostics.time.sleep') as sleep:
                with self.assertRaisesRegex(RuntimeError, 'explicit failure before exit'):
                    wait_for_native_exit(process, path, 'CAPTURE COMPLETE')
            sleep.assert_not_called()
            process.wait.assert_not_called()

    def test_capture_success_without_normal_shutdown_times_out(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'process.log'
            path.write_text('CAPTURE COMPLETE\nSaving worlds\n')
            process = Mock(); process.poll.return_value = None
            with patch('scripts.run_backport_client_diagnostics.time.monotonic', side_effect=[0, 1, 121]), \
                    patch('scripts.run_backport_client_diagnostics.time.sleep'):
                with self.assertRaisesRegex(TimeoutError, 'normal client/server shutdown'):
                    wait_for_native_exit(process, path, 'CAPTURE COMPLETE')
            process.wait.assert_not_called()

    def test_native_exit_code_is_preserved_for_postprocessing(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'process.log'; path.write_text('CAPTURE COMPLETE\n')
            process = Mock(); process.poll.side_effect = [None, 17]; process.wait.return_value = 17
            with patch('scripts.run_backport_client_diagnostics.time.sleep'):
                self.assertEqual(17, wait_for_native_exit(process, path, 'CAPTURE COMPLETE'))

    def test_cache_proof_requires_both_rejection_and_positive_reuse_at_an_identical_revision(self):
        original = {'status': 'PASS', 'worldHash': '1', 'revision': 42, 'cells': 262144, 'contentFingerprint': '111'}
        foreign = original | {'contentFingerprint': '222'}
        report = {'schemaVersion': 1, 'normalDisconnects': 3, 'revision': 42, 'contentFingerprint': '111',
                  'metadataInstalls': [{'cacheReused': index == 2, 'presentBeforeStreaming': 262144 if index == 2 else 0,
                                       'clientContent': '111' if index == 2 else '0', 'serverContent': '111', 'revision': 42}
                                      for index in range(3)]}
        validate_cache_observations(report, original, foreign)
        # Initial cold metadata precedes the fully settled authoritative baseline.
        report['metadataInstalls'][0]['revision'] = 11
        report['metadataInstalls'][0]['serverContent'] = '333'
        validate_cache_observations(report, original, foreign)
        for wrong in [original, foreign | {'revision': 43}, foreign | {'status': 'PARTIAL'}]:
            with self.assertRaises(RuntimeError): validate_cache_observations(report, original, wrong)
        for key, wrong in [('cacheReused', True), ('presentBeforeStreaming', 1), ('clientContent', '111')]:
            import copy
            invalid = copy.deepcopy(report); invalid['metadataInstalls'][1][key] = wrong
            with self.assertRaises(RuntimeError): validate_cache_observations(invalid, original, foreign)
        invalid = copy.deepcopy(report); invalid['metadataInstalls'][1]['revision'] = 11
        with self.assertRaises(RuntimeError): validate_cache_observations(invalid, original, foreign)

    def test_first_run_normalization_preserves_fixture_graphics_and_is_idempotent(self):
        with tempfile.TemporaryDirectory() as directory:
            runtime = Path(directory)
            path = runtime / 'options.txt'
            path.write_text('guiScale:4\nrenderDistance:28\ngraphicsMode:2\n'
                            'maxFps:240\nenableVsync:true\nmaxFps:5\nonboardAccessibility:true\n')
            normalize_profile_options(runtime)
            first = path.read_text()
            normalize_profile_options(runtime)
            self.assertEqual(first, path.read_text())
            self.assertTrue(first.startswith('guiScale:4\nrenderDistance:28\ngraphicsMode:2\n'))
            self.assertEqual(['maxFps:60'],
                             [line for line in first.splitlines() if line.startswith('maxFps:')])
            self.assertEqual(['enableVsync:false'],
                             [line for line in first.splitlines() if line.startswith('enableVsync:')])
            self.assertEqual(1, first.count('onboardAccessibility:false'))
            self.assertIn('tutorialStep:none\n', first)
            self.assertIn('pauseOnLostFocus:false\n', first)
            normalize_profile_options(runtime, tutorial_step='movement')
            self.assertEqual(['tutorialStep:movement'], [
                line for line in path.read_text().splitlines() if line.startswith('tutorialStep:')])

    def test_master_volume_is_verified_after_creation_and_reset(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            profile = root / 'client'
            options = profile / 'options.txt'
            mute_test_client(profile, root)
            self.assertEqual('soundCategory_master:0.0\n', options.read_text())
            options.write_text('guiScale:4\nsoundCategory_master:1.0\nsoundCategory_master:0.7\n')
            mute_test_client(profile, root)
            self.assertEqual('guiScale:4\nsoundCategory_master:0.0\n', options.read_text())
            with self.assertRaises(ValueError):
                mute_test_client(root, profile)
            options.write_text('soundCategory_master:1.0\n')
            with patch('scripts.mute_backport_test_client.os.replace'):
                with self.assertRaisesRegex(ValueError, 'Cannot verify'):
                    mute_test_client(profile, root)

    def test_unicode_build_identity_stays_on_the_native_argument_boundary(self):
        label = '1.4 development · 1.4.0-dev.1+mc1.21.1'
        recipes = {case.name: case for case in cases()}
        self.assertEqual(['-Dringworld.atlasUiExpectedBuildLabel=' + label],
                         build_identity_arguments(recipes['atlas-ui'], label))
        self.assertEqual([], build_identity_arguments(recipes['underwater'], label))

    def test_every_projection_environment_keeps_three_raw_windows_and_native_verifier(self):
        recipes = cases()
        self.assertEqual(len(recipes), len({case.name for case in recipes}))
        for environment in ('noon', 'dusk', 'night', 'rain'):
            recipe = next(case for case in recipes if case.name == 'production-' + environment)
            self.assertEqual((3, 3, 'medium', 'verifyProductionProjectionClient'),
                             (recipe.captures, recipe.raw_frames, recipe.master, recipe.verifier))
            self.assertEqual(environment, recipe.properties['projectionEnvironment'])
            self.assertEqual(environment, recipe.gradle_properties['ProjectionEnvironment'])

    def test_safe_small_matrix_lifecycle_and_new_native_controls_are_not_omitted(self):
        recipes = {case.name: case for case in cases()}
        for distance in (6, 12, 28):
            recipe = recipes['small-seam-rims-' + str(distance)]
            self.assertEqual(('small', 4, 1), (recipe.master, recipe.captures, recipe.raw_frames))
        for name in ('creation-ui', 'atlas-ui', 'map-compass', 'curved-objects',
                     'production-lifecycle', 'layout-switch', 'underwater', 'horizon',
                     'floating-atlas', 'walls', 'altitude', 'clouds', 'foliage', 'streaming',
                     'fabulous-noon', 'fabulous-rain'):
            self.assertIn(name, recipes)
        self.assertEqual(7, recipes['underwater'].captures)
        self.assertEqual('First', recipes['layout-switch'].properties['layoutSwitchFirst'])
        self.assertEqual('Second', recipes['layout-switch'].properties['layoutSwitchSecond'])

    def test_unverified_native_controls_require_every_named_image(self):
        for recipe in cases():
            if recipe.verifier is None:
                self.assertEqual(recipe.captures, len(required_native_captures(recipe)))


if __name__ == '__main__': unittest.main()

"""Host launch contracts, argument preservation and Windows tree cleanup."""

import json
import os
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import Mock, patch

import qualification_host as host


class QualificationHostTest(unittest.TestCase):
    def test_posix_keeps_existing_wrapper(self):
        with patch.object(host, "is_windows", return_value=False):
            root = Path("/checkout")
            self.assertEqual(host.gradle_argv(root), (str(root / "gradlew"),))

    def test_windows_uses_reviewed_wrapper_without_command_interpreter(self):
        root = Path("checkout space %PATH% & Unicode \u2713")
        with patch.object(host, "is_windows", return_value=True):
            command = host.gradle_argv(root)
        self.assertEqual(command, ("java", "-classpath",
                         str(root / "gradle/wrapper/gradle-wrapper.jar"),
                         "org.gradle.wrapper.GradleWrapperMain"))
        arguments = (*command, "-Pfixture=space %PATH% & literal")
        # Exercise the real host's subprocess argument roundtrip, including
        # Windows CI, without needing Gradle downloads or a game runtime.
        result = subprocess.run([sys.executable, "-c",
            "import json,sys; print(json.dumps(sys.argv[1:]))", *arguments],
            check=True, capture_output=True, text=True)
        self.assertEqual(json.loads(result.stdout), list(arguments))

    def test_neoforge_windows_uses_installed_argument_files(self):
        self.assertEqual(host.neoforge_windows_argv("26.3.0.7-beta"), (
            "java", "@user_jvm_args.txt",
            "@libraries/net/neoforged/neoforge/26.3.0.7-beta/win_args.txt", "nogui"))

    def test_windows_timeout_kills_descendants_and_reaps_parent(self):
        process = Mock(pid=1234)
        process.poll.return_value = None
        with patch.object(host, "is_windows", return_value=True), \
                patch.object(host.subprocess, "run") as run:
            host.terminate_process_tree(process)
        self.assertEqual(run.call_args.args[0][1:], ["/PID", "1234", "/T", "/F"])
        self.assertTrue(run.call_args.kwargs["check"])
        process.wait.assert_called_once_with(timeout=5)

    def test_failed_windows_tree_cleanup_is_not_reported_as_success(self):
        process = Mock(pid=1234)
        process.poll.return_value = None
        with patch.object(host, "is_windows", return_value=True), \
                patch.object(host.subprocess, "run",
                             side_effect=subprocess.CalledProcessError(128, "taskkill")):
            with self.assertRaises(subprocess.CalledProcessError):
                host.terminate_process_tree(process)
        process.wait.assert_not_called()

    def test_windows_process_can_exit_before_taskkill_finds_it(self):
        process = Mock(pid=1234)
        process.poll.side_effect = [None, 0]
        with patch.object(host, "is_windows", return_value=True), \
                patch.object(host.subprocess, "run",
                             side_effect=subprocess.CalledProcessError(128, "taskkill")):
            host.terminate_process_tree(process)
        process.wait.assert_called_once_with(timeout=5)

    def test_other_windows_cleanup_errors_still_fail_after_process_exits(self):
        process = Mock(pid=1234)
        process.poll.side_effect = [None, 0]
        with patch.object(host, "is_windows", return_value=True), \
                patch.object(host.subprocess, "run",
                             side_effect=subprocess.CalledProcessError(1, "taskkill")):
            with self.assertRaises(subprocess.CalledProcessError):
                host.terminate_process_tree(process)
        process.wait.assert_not_called()

    def test_windows_taskkill_race_requires_only_our_exited_child(self):
        prefix = f"ERROR: The process with PID 1234 (child process of PID {os.getpid()}) could not be terminated.\r\n".encode()
        gone = prefix + b"Reason: There is no running instance of the task.\r\r\n"
        for status, diagnostic, accepted in (
                (0, gone, True), (None, gone, False),
                (0, gone.replace(b"PID 1234 ", b"PID 5678 "), False),
                (0, gone + prefix + b"Reason: Access is denied.", False),
                (0, prefix + b"Reason: Access is denied.", False)):
            with self.subTest(status=status, diagnostic=diagnostic):
                process = Mock(pid=1234)
                process.poll.side_effect = [None, status]
                error = subprocess.CalledProcessError(255, "taskkill", stderr=diagnostic)
                with patch.object(host, "is_windows", return_value=True), \
                        patch.object(host.subprocess, "run", side_effect=error):
                    if accepted:
                        host.terminate_process_tree(process)
                        process.wait.assert_called_once_with(timeout=5)
                    else:
                        with self.assertRaises(subprocess.CalledProcessError):
                            host.terminate_process_tree(process)


if __name__ == "__main__":
    unittest.main()

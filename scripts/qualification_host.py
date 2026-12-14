"""Host-specific launch and timeout primitives for release qualification."""

from __future__ import annotations

import os
from pathlib import Path
import signal
import stat
import subprocess
import sys


def is_windows() -> bool:
    return sys.platform == "win32"


def filesystem_path(path: Path) -> Path:
    """Use native extended paths on Windows without changing evidence identities."""
    if os.name != "nt":
        return path
    text = str(path.absolute())
    if text.startswith("\\\\?\\"):
        return path
    if text.startswith("\\\\"):
        return Path("\\\\?\\UNC\\" + text[2:])
    return Path("\\\\?\\" + text)


def is_path_link(path: Path) -> bool:
    """Windows directory junctions redirect traversal just like symbolic links."""
    if os.name != "nt":
        return path.is_symlink()
    try:
        info = path.lstat()
    except (FileNotFoundError, NotADirectoryError):
        return False
    return stat.S_ISLNK(info.st_mode) or info.st_reparse_tag == stat.IO_REPARSE_TAG_MOUNT_POINT


def traverses_link(path: Path, root: Path) -> bool:
    # Inspect the supplied spelling. resolve() would hide an intermediate
    # link that points back inside root and passes the containment check.
    try:
        parts = path.absolute().relative_to(root.absolute()).parts
    except ValueError:
        return True
    if ".." in parts or is_path_link(root):
        return True
    current = root
    for part in parts:
        current /= part
        if is_path_link(current):
            return True
    return False


def gradle_argv(repository: Path) -> tuple[str, ...]:
    if is_windows():
        # Run the checked-in wrapper directly. Avoid cmd.exe/batch expansion
        # of spaces, percent signs and metacharacters in paths/properties.
        return ("java", "-classpath", str(repository / "gradle/wrapper/gradle-wrapper.jar"),
                "org.gradle.wrapper.GradleWrapperMain")
    return (str(repository / "gradlew"),)


def neoforge_windows_argv(version: str) -> tuple[str, ...]:
    return ("java", "@user_jvm_args.txt",
            f"@libraries/net/neoforged/neoforge/{version}/win_args.txt", "nogui")


def terminate_process_tree(process: subprocess.Popen, *, timeout: int = 5) -> None:
    if process.poll() is not None:
        return
    if is_windows():
        # /T includes Gradle's Java/Minecraft children; terminating only the
        # parent leaves locks, ports and log pipes held after a timeout.
        system_root = Path(os.environ.get("SystemRoot", r"C:\Windows"))
        try:
            subprocess.run(
                [str(system_root / "System32/taskkill.exe"), "/PID", str(process.pid), "/T", "/F"],
                check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE, timeout=timeout,
            )
        except subprocess.CalledProcessError as error:
            # A PID already gone at lookup returns 128. If our direct child
            # exits just after lookup, taskkill can instead report 255. Match
            # that one diagnostic in full so a failed descendant still fails.
            exited_during_kill = error.returncode == 255 and (error.stderr or b"").strip().splitlines() == [
                f"ERROR: The process with PID {process.pid} (child process of PID {os.getpid()}) could not be terminated.".encode(),
                b"Reason: There is no running instance of the task.",
            ]
            if (error.returncode != 128 and not exited_during_kill) or process.poll() is None:
                raise
        process.wait(timeout=timeout)
        return
    os.killpg(process.pid, signal.SIGTERM)
    try:
        process.wait(timeout=timeout)
    except subprocess.TimeoutExpired:
        os.killpg(process.pid, signal.SIGKILL)
        process.wait(timeout=timeout)

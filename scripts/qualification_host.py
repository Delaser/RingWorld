"""Shared path handling for release qualification."""

from __future__ import annotations

import os
from pathlib import Path
import stat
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

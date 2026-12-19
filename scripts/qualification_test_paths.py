"""Native link fixtures for machines without the Windows symlink privilege."""

from pathlib import Path
import sys
import tempfile

if __package__:
    from .qualification_host import filesystem_path
else:
    from qualification_host import filesystem_path


def long_tree_tempdir():
    """Use the same extended Windows root for creation and automatic cleanup."""
    return tempfile.TemporaryDirectory(dir=filesystem_path(Path(tempfile.gettempdir())))


def directory_link(link: Path, target: Path) -> None:
    try:
        link.symlink_to(target, target_is_directory=True)
    except OSError as error:
        if sys.platform != "win32" or error.winerror != 1314:
            raise
        # A real directory junction exercises traversal without elevated privileges.
        import _winapi
        _winapi.CreateJunction(str(target.absolute()), str(link.absolute()))
    if not link.samefile(target):
        raise AssertionError(f"fixture link does not reach {target}")

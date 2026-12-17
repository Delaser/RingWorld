"""Set and verify master volume immediately before launching a disposable Minecraft client."""
import argparse
import os
from pathlib import Path
from tempfile import NamedTemporaryFile


def mute_test_client(profile: Path, run_root: Path) -> None:
    profile = profile.resolve()
    root = run_root.resolve()
    if root not in profile.parents:
        raise ValueError(f'Test profile must be below its isolated run root: {profile}')
    profile.mkdir(parents=True, exist_ok=True)
    options = profile / 'options.txt'
    if options.is_symlink() or options.resolve().parent != profile:
        raise ValueError(f'Linked test options file: {options}')
    key = 'soundCategory_master:'
    muted = key + '0.0'
    lines = options.read_text(encoding='utf-8-sig').splitlines() if options.exists() else []
    if [line for line in lines if line.startswith(key)] != [muted]:
        lines = [line for line in lines if not line.startswith(key)]
        with NamedTemporaryFile(dir=profile, delete=False, mode='w', encoding='utf-8') as out:
            temporary = Path(out.name)
            out.write('\n'.join([*lines, muted]) + '\n')
        try:
            os.replace(temporary, options)
        finally:
            temporary.unlink(missing_ok=True)
    saved = options.read_text(encoding='utf-8-sig').splitlines()
    if [line for line in saved if line.startswith(key)] != [muted]:
        raise ValueError(f'Cannot verify silent master volume: {options}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('profile', type=Path)
    profile = parser.parse_args().profile
    mute_test_client(profile, Path(__file__).resolve().parents[1] / 'dist/qualification')

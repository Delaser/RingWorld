"""Check actual displayed terrain in the fixed portal and rebase fixtures."""
from __future__ import annotations

import argparse
from hashlib import sha256
import json
from pathlib import Path
import re
import tempfile

from PIL import Image, ImageChops, __version__ as pillow_version

# Camera-specific samples. Arrival may legitimately show the load overlay.
SAMPLES = {
    "portal": ("late105", "late165", "reverse"),
    "rebase": ("before", "first", "reset"),
}


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return sha256(stream.read()).hexdigest()


def measure(path: Path) -> dict:
    """Count local changes in lightness and how widely they cover the view."""
    with Image.open(path, formats=("PNG",)) as image:
        w, h = image.size
        if w < 320 or h < 180:
            raise ValueError(f"{path} is too small")
        center = image.convert("RGB").crop((w // 8, h // 8, 7 * w // 8, 7 * h // 8))
        light = center.resize((320, 180), Image.Resampling.BICUBIC).convert("L")
    edges = ImageChops.lighter(
        ImageChops.difference(light, ImageChops.offset(light, 1, 0)),
        ImageChops.difference(light, ImageChops.offset(light, 0, 1)),
    )
    # Ignore each tile's leading row and column, including the offset wrap.
    counts = [
        sum(edges.crop((x + 1, y + 1, x + 20, y + 20)).histogram()[6:])
        for y in range(0, 180, 20) for x in range(0, 320, 20)
    ]
    return {"size": [w, h], "edges": sum(counts), "tiles": sum(c > 15 for c in counts)}


def first_sections(path: Path) -> dict[str, int]:
    """Read the three matching, pre-swap renderer measurements."""
    log = path.read_text(encoding="utf-8", errors="replace")
    counts = {}
    for key, point in zip(SAMPLES["rebase"], ("1 5", "2 1", "3 1"), strict=True):
        hits = re.findall(rf"BP PRESENT {point} draws=\d+ visible=(\d+)\b", log)
        if len(hits) != 1:
            raise ValueError(f"expected exactly one pre-swap measurement for {key}")
        counts[key] = int(hits[0])
    return counts


def assess(case: str, frames: dict) -> list[str]:
    reasons = []
    if len({tuple(frame["size"]) for frame in frames.values()}) != 1:
        reasons.append("window size changed")
    if case == "portal":
        # A portal edge or the HUD can survive a total loss of terrain.
        # Require distributed detail on both stationary views and after turning.
        for key, sample in frames.items():
            if sample["tiles"] < 48 or sample["edges"] < 1800:
                reasons.append(f"{key} lacks distributed terrain detail")
    else:
        ref = frames["before"]
        if ref["sections"] <= 0 or ref["edges"] < 3000 or ref["tiles"] < 50:
            reasons.append("insufficient detail before the shift")
        for key in ("first", "reset"):
            sample = frames[key]
            if any(sample[m] < 0.75 * ref[m] for m in ("edges", "tiles", "sections")):
                reasons.append(f"{key} lost more than a quarter of detail or visible sections")
    return reasons


def check(case: str, game: str, loader: str, jar: Path, renderer: Path | None,
          paths: list[Path], receipt: Path, present_log: Path | None = None) -> dict:
    if (case == "rebase") != (present_log is not None):
        raise ValueError("the presentation log applies to rebase and is required there")
    inputs = [jar, *paths] + ([renderer] if renderer else [])
    if present_log:
        inputs.append(present_log)
    if len({path.resolve() for path in [*inputs, receipt]}) != len(inputs) + 1:
        raise ValueError("use distinct input and receipt paths")
    frames = dict(zip(SAMPLES[case], paths, strict=True))
    identity = {
        "case": case, "game": game, "loader": loader,
        "product": digest(jar), "renderer": digest(renderer) if renderer else "vanilla",
        "checker": digest(Path(__file__)), "pillow": pillow_version,
        "presentation": digest(present_log) if present_log else None,
        "png": {name: digest(path) for name, path in frames.items()},
    }
    if receipt.is_file():
        try:
            old = json.loads(receipt.read_bytes())
            if (old["identity"] == identity and old["passed"] is True
                    and set(old["frames"]) == set(frames) and not assess(case, old["frames"])):
                return old
        except (ValueError, KeyError, TypeError):
            pass
    metrics = {name: measure(path) for name, path in frames.items()}
    if present_log:
        for name, count in first_sections(present_log).items():
            metrics[name]["sections"] = count
    reasons = assess(case, metrics)
    result = dict(identity=identity, frames=metrics, passed=not reasons, failures=reasons)
    receipt.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=receipt.parent, delete=False) as tmp:
        tmp.write((json.dumps(result, indent=2) + "\n").encode())
    Path(tmp.name).replace(receipt)
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("case", choices=SAMPLES)
    parser.add_argument("--game", required=True)
    parser.add_argument("--loader", required=True)
    parser.add_argument("--jar", required=True, type=Path)
    renderer = parser.add_mutually_exclusive_group(required=True)
    renderer.add_argument("--renderer", type=Path)
    renderer.add_argument("--vanilla", action="store_true")
    parser.add_argument("--frames", type=Path, required=True, nargs=3,
                        help="portal: late105 late165 reverse. rebase: before first reset")
    parser.add_argument("--present-log", type=Path, help="BP PRESENT log for rebase")
    parser.add_argument("--receipt", required=True, type=Path)
    args = parser.parse_args()
    result = check(args.case, args.game, args.loader, args.jar, args.renderer,
                   args.frames, args.receipt, args.present_log)
    print(json.dumps(result))
    return 0 if result["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

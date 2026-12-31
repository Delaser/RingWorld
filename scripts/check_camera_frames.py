"""Check the first completed 26.4 Fabric views when following and leaving a moving conductor."""
from __future__ import annotations

import argparse
from collections import Counter
import json
from pathlib import Path
import re

from PIL import Image, ImageChops, __version__ as pillow_version

if __package__:
    from .check_terrain_frames import digest
else:
    from check_terrain_frames import digest

FRAMES = tuple((phase, n) for phase in ("cold", "return") for n in (1, 2, 5, 12, 24, 48))
PACK = "ComplementaryReimagined_r5.10.zip"


def require(ok: bool, message: str) -> None:
    if not ok:
        raise ValueError(message)


def detail(path: Path) -> dict:
    """Average out the spy filter. Count distributed horizontal contrast, excluding the borders."""
    with Image.open(path, formats=("PNG",)) as image:
        w, h = image.size
        require((w, h) == (960, 540), f"unexpected camera window {path}")
        area = image.crop((w // 8, h // 4, 7 * w // 8, 7 * h // 8))
        grey = area.convert("L").resize((96, 48), Image.Resampling.BOX)
    delta = ImageChops.difference(grey, ImageChops.offset(grey, 1, 0)).crop((1, 0, 96, 48))
    tiles = sum(sum(delta.crop((x, y, min(x + 8, 95), y + 8)).histogram()[6:]) >= 4
                for x in range(0, 95, 8) for y in range(0, 48, 8))
    return {"horizontal": sum(delta.histogram()[6:]), "tiles": tiles}


def visible(values: dict, phase: str, number: int) -> bool:
    # First acquisition can show only distant terrain. The return looks towards the wall.
    minimum, tiles = (750, 40) if phase == "return" else (180, 9) if number == 1 else (260, 18)
    return values["horizontal"] >= minimum and values["tiles"] >= tiles


def poses(log: str) -> dict:
    # The tick-end camera can still describe the previous draw. Use the actual render pass.
    samples = re.findall(r"COLD FRAME (\d+) tick=(\d+) body=(true|false) gap=\d+ "
                         r"x=(\S+) z=(\S+) eye=(\S+) ", log)
    records = {}
    last = -1
    for number, tick, body, x, z, eye in samples:
        phase = "return" if body == "true" else "cold"
        if (phase, int(number)) not in FRAMES:
            continue
        key = phase + number
        require(key not in records and int(tick) >= last, f"repeated or reordered {key}")
        last = int(tick)
        records[key] = {"tick": last, "x": float(x), "z": float(z), "eye": float(eye)}
    require(list(records) == [p + str(n) for p, n in FRAMES], "wrong camera frame sequence")
    return records


def completed_poses(log: str, records: dict) -> None:
    """Cross-check the render-return probe in current runs against the same level pass."""
    events = re.findall(r"V31 PRESENT (\w+) body=(true|false) camera=\(([^)]+)\) "
                        r"subject=\(([^)]+)\) ready=(true|false) quality=(\w+)", log)
    require([event[0] for event in events] == list(records), "missing or repeated final camera pose")
    require(len({event[-1] for event in events}) == 1, "quality changed during camera capture")
    for key, body, camera, subject, ready, quality in events:
        row = records[key]
        x, y, z = map(float, camera.split(","))
        eye, _, seat_z = map(float, subject.split(","))
        require((body == "true") == key.startswith("return")
                and (x, z, eye) == (row["x"], row["z"], row["eye"]) and abs(z - seat_z) <= 1,
                f"camera changed before presenting {key}")
        row.update(y=y, ready=ready == "true", quality=quality)
    quality = events[0][-1]
    require(quality in ("MEDIUM", "ULTRA"), "unexpected fixture quality")
    if quality == "ULTRA":
        before, session, _ = log.partition("COLD SESSION 1 ")
        require(session and "Hybrid active center=" in before and "V31 SETTLED ULTRA" in before,
                "no complete Ultra window before possession")


def verify(folder: Path) -> dict:
    """Read a stopped moving-platform session without changing any of its evidence."""
    root = folder / "A"
    result = json.loads((folder / "result.json").read_bytes())
    install = json.loads((root / "installed.json").read_bytes())
    receipt = json.loads((root / "receipt.json").read_bytes())
    # Historical platform probes saved the same image hashes in floor.json.
    manifest = folder / "review.json"
    if not manifest.exists():
        manifest = folder / "floor.json"
    review = json.loads(manifest.read_bytes())["roles"]["A"]
    shots = review["shots"]
    candidate = install["candidate"]
    require(candidate["game"] == "26.4" and candidate["loader"] == "fabric"
            and install["role"] == "A", "wrong camera fixture")
    require(result["exit"] == receipt["exit"] == receipt["master"] == 0 and install["muted"],
            "unsuccessful or unmuted run")
    settings = (root / "options.txt").read_text(encoding="utf-8").splitlines()
    require([line for line in settings if line.startswith("soundCategory_master:")]
            == ["soundCategory_master:0.0"] and "renderDistance:8" in settings, "wrong client settings")
    recorded = review["log" if manifest.name == "review.json" else "sha"]
    require(result["A"] == receipt["logs"] == recorded == digest(root / "console.log"), "client log changed")
    mods = {jar.name: digest(jar) for jar in (root / "mods").glob("*.jar")}
    require(receipt["mods"] == install["mods"] == mods and "probe.jar" in mods, "installation changed")
    require([v for k, v in mods.items() if k.startswith("ringworld-")] == [candidate["sha256"]],
            "candidate mismatch")
    log = (root / "console.log").read_text(encoding="utf-8", errors="replace")
    require("Loading Minecraft 26.4 with Fabric Loader " in log, "wrong game or loader")
    iris = any(name.startswith("iris-") for name in mods)
    require(iris == ("pack" in install) == ("Using shaderpack: " in log), "wrong shader pack profile")
    if iris:
        require(digest(root / "shaderpacks" / PACK) == install["pack"]
                and "Using shaderpack: " + PACK in log and "Failed to compile" not in log,
                "inactive or changed shader pack")
    records = poses(log)
    if manifest.name == "review.json" or "V31 PRESENT " in log:
        completed_poses(log, records)
    completed = Counter(re.findall(r"presented Saved screenshot as (A0presented\S+\.png)\s*$",
                                   log, re.MULTILINE))
    require(completed == Counter(f"A0presented{k}.png" for k in records), "missing or ambiguous final frames")
    failures = []
    for phase, n in FRAMES:
        key = phase + str(n)
        row = records[key]
        # Bound interpolation and reject a detailed view of the previous location.
        home = phase == "return"
        if not (abs(row["eye"] - row["x"]) <= 4 and abs(row["z"] - (16.5 if home else 9.5)) <= 1
                and (abs(row["eye"] % 2048 - 1027.5) <= 1 if home
                     else abs((row["eye"] + 1024) % 2048 - 1024) <= 64)):
            failures.append(f"{key} shows the wrong camera")
        for stage, prefix in (("completed", "A0presented"), ("intermediate", "A0")):
            name = prefix + key + ".png"
            path = root / "screenshots" / name
            require(receipt["screens"].count(name) == 1 and shots[name] == digest(path),
                    f"missing or changed screenshot {name}")
            metrics = detail(path)
            row[stage] = dict(metrics, sha256=shots[name], visible=visible(metrics, phase, n))
        if not row["completed"]["visible"]:
            failures.append(f"{key} lacks detail after compositing")
    return {"passed": not failures, "failures": failures, "frames": records,
            "identity": {"source": candidate["head"], "product": candidate["sha256"], "mods": mods,
                         "pack": install.get("pack"), "log": receipt["logs"], "manifest": digest(manifest),
                         "checker": digest(Path(__file__)), "pillow": pillow_version}}


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("session", type=Path)
    parser.add_argument("--receipt", type=Path, help="new file outside the captured session")
    args = parser.parse_args()
    result = verify(args.session)
    text = json.dumps(result, indent=2, allow_nan=False)
    if args.receipt:
        require(not args.receipt.resolve().is_relative_to(args.session.resolve()),
                "keep the receipt outside the captured session")
        with args.receipt.open("x", encoding="utf-8") as output:
            output.write(text + "\n")
    print(text)
    return 0 if result["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

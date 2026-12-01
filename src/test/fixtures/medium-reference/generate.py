"""Compile the pinned numerical classes and export the step-2 test vectors with Java 21."""
import argparse
from pathlib import Path
import os
import subprocess
import tempfile


REFERENCE = "9abac63d124b1941bab1117cdc6d0030cd526b5c"
CLASSES = ("RingTerrainAtlas", "RingSurfaceMesh", "RingGeometry", "RingLodQuality",
           "RingRenderProfile", "RingWaterColor")
HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]


def observe_heights(source):
    # The reference discards intrinsic heights after projecting to float. Observe the
    # height at its original emission site. Leave each original vertex call intact.
    marker = "        default void sideColor(int rgb) { }"
    assert source.count(marker) == 1
    source = source.replace(marker, marker + "\n        default void height(float value) { }")
    for start, height, count in [
        ("consumer.vertex(positionsX[a]", "heights[a]", 2),
        ("consumer.vertex(positionsX[b]", "heights[b]", 1),
        ("consumer.vertex(positionsX[point]", "heights[point]", 1),
        ("consumer.vertex((float)(radius * sine[segment])", "y", 1),
    ]:
        assert source.count(start) == count, start
        source = source.replace(start, f"consumer.height({height});\n            {start}")
    assert source.count("consumer.vertex(") == 5
    return source


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--java-home", required=True, type=Path)
    parser.add_argument("--classpath-file", required=True, type=Path,
                        help="One line containing the mapped 1.21.1 compile classpath")
    parser.add_argument("--output", required=True, type=Path, help="New or empty output directory")
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(exist_ok=True, parents=True)
    if any(output.iterdir()):
        parser.error("--output must be empty")
    cp = args.classpath_file.read_text(encoding="utf-8").strip()
    if not cp or "\n" in cp:
        parser.error("--classpath-file must contain one classpath")
    with tempfile.TemporaryDirectory() as temporary:
        temp = Path(temporary)
        files = []
        for name in CLASSES:
            git_path = f"src/main/java/dev/ringworld/world/{name}.java"
            raw = subprocess.check_output(["git", "show", f"{REFERENCE}:{git_path}"], cwd=REPO)
            path = temp / (name + ".java")
            if name == "RingSurfaceMesh":
                raw = observe_heights(raw.decode("utf-8")).encode("utf-8")
            path.write_bytes(raw)
            files.append(path)
        # Argfiles accommodate the long Windows mapped dependency classpath.
        def invoke(tool, arguments):
            argfile = temp / (tool + ".args")
            argfile.write_text("\n".join('"' + str(arg).replace(chr(92), "/") + '"' for arg in arguments),
                               encoding="utf-8")
            subprocess.run([str(args.java_home / "bin" / tool), "@" + str(argfile)],
                           cwd=REPO, check=True)

        invoke("javac", ["--release", "21", "-proc:none", "-cp", cp, "-d", temp,
                         *files, HERE / "MediumAtlasOracle.java"])
        invoke("java", ["-Xmx256m", "-XX:ActiveProcessorCount=2", "-cp", str(temp) + os.pathsep + cp,
                        "dev.ringworld.world.MediumAtlasOracle", REFERENCE,
                        REPO / "src/test/resources/dev/ringworld/world", output])


if __name__ == "__main__":
    main()

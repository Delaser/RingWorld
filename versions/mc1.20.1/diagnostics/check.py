"""Standalone, single-core Java 17 diagnostic for the 1.20.1 backport."""
import argparse
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]
TESTS = (
    "RingTerrainAtlasTest", "RingTerrainAtlasWaterTest", "RingAtlasLayerTest",
    "RingAtlasSideColorTest", "RingSurfaceLodTest", "RingSurfaceMeshTest",
    "RingSurfaceRowUpdatesTest", "RingAtlasRecaptureQueueTest",
    "RingAtlasCacheWriterReuseTest", "RingProtocolCodecTest",
)


def classpath(files):
    return os.pathsep.join(map(str, files))


def run(command, log):
    with log.open("wb") as stream:
        result = subprocess.run(command, cwd=REPO, stdout=stream, stderr=subprocess.STDOUT)
    return result.returncode


def verify_inputs(target, cache):
    groups = {}
    for group, records in json.loads((HERE / "inputs.json").read_text()).items():
        base = target if group in {"target", "junit", "dh", "libraries", "optional"} else cache
        files = []
        for record in records:
            path = base / record["path"]
            if hashlib.sha256(path.read_bytes()).hexdigest() != record["sha256"]:
                raise ValueError(f"input checksum mismatch {path}")
            files.append(path)
        groups[group] = files
    return groups


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("scope", choices=["shared", "shared-forge", "test-compile", "atlas", "sections", "shaders", "cache", "dh", "topology", "mesh", "recapture", "presence", "light", "handoff"])
    parser.add_argument("--jdk", type=Path, required=True, help="Java 17 installation root")
    parser.add_argument("--inputs", type=Path, required=True, help="directory with verified target inputs")
    parser.add_argument("--cache", type=Path, default=Path.home() / ".gradle/caches/modules-2/files-2.1")
    args = parser.parse_args()
    inputs = args.inputs.resolve()
    jars = verify_inputs(inputs, args.cache.resolve())
    work = Path(tempfile.mkdtemp(prefix=args.scope + "-", dir=inputs))
    print("Evidence directory", work, flush=True)
    java = args.jdk.resolve() / "bin/java"
    javac = args.jdk.resolve() / "bin/javac"
    version = subprocess.check_output([javac, "-version"], text=True).strip()
    if not version.startswith("javac 17."):
        raise ValueError(f"expected Java 17 compiler, found {version}")
    jvm = [java, "-XX:ActiveProcessorCount=1", "-Xmx256m"]
    signatures = work / "signatures.jar"
    mapping = inputs / "client.txt"
    client = inputs / "client.jar"
    subprocess.run([*jvm, "-cp", classpath(jars["asm"] + jars["srg"]), HERE / "TargetSignatures.java",
                    mapping, client, signatures], check=True)
    out = work / "classes"
    out.mkdir()
    roots = [REPO / "src/main/java", REPO / "src/client/java"]
    renderers = jars["optional"][2:] if args.scope == "shared-forge" else jars["optional"][:2]
    deps = [signatures, *jars["libraries"], *jars["dh"], *jars["junit"], *renderers,
            *jars["mixin"], *jars["annotations"], *jars["asm"], *jars["loader"]]
    options = ["--release", "17", "-proc:none", "-encoding", "UTF-8", "-Xmaxerrs", "2000",
               "-classpath", classpath(deps), "-d", str(out)]
    if args.scope in {"shared", "shared-forge", "test-compile"}:
        if args.scope == "test-compile":
            roots.append(REPO / "src/test/java")
        sources = sorted(path for root in roots for path in root.rglob("*.java"))
    else:
        test_root = REPO / "src/test/java"
        names = {
            "atlas": TESTS,
            "handoff": ("RingSurfaceWeatherTest", "RingStreamingProxyCoverageTest", "RingRenderProfileTest",
                        "RingAtlasLightGpuSourceContractTest", "SodiumListCoverageTest",
                        "RingSurfaceMeshTest", "RingOptionalVisualSmokeSourceContractTest"),
            "presence": ("RingAtlasChunkPresenceTest", "RingAtlasLightGpuSourceContractTest",
                         "RingWallAppearanceSourceContractTest"),
            "light": ("RingAtlasLightRecaptureTest", "RingAtlasSurfaceInvalidationTest", "RingAtlasRecaptureQueueTest"),
            "recapture": ("RingAtlasRecaptureQueueTest",),
            "mesh": ("RingSurfaceMeshFrozenStreamTest", "RingTerrainAtlasSampleAllocationTest",
                     "RingSurfaceMeshBytesTest", "RingSurfaceIntrinsicStreamTest",
                     "RingSurfaceBuildWorkspaceTest", "RingSurfaceBuildSnapshotTest",
                     "RingSurfaceSamplingContextTest", "RingSurfaceMeshRefreshPolicyTest",
                     "RingSurfacePlaceholderTest", "RingSurfaceMorphTest"),
            "topology": ("RingChunkTopologyTest", "RingEntityTrackingTest", "RingMapCompassSupportTest",
                         "RingPortalDestinationBoundsTest", "RingChunkWriteTrackerTest"),
            "dh": (),
            "sections": ("RingAtlasSectionDecoderTest",),
            "shaders": ("LegacyTerrainShadersTest", "SodiumListCoverageTest"),
            "cache": ("RingAtlasContentIdentityTest", "RingAtlasCacheImageTest", "RingAtlasCacheWriterTest",
                      "RingWorldSettingsStorageTest", "RingProtocolIdentityTest"),
        }[args.scope]
        sources = [next(test_root.rglob(name + ".java")) for name in names]
        if args.scope == "shaders":
            sources.append(HERE / "PinnedShaderSourcesTest.java")
        if args.scope == "dh":
            sources.append(HERE / "PinnedDhSurfaceTest.java")
        options.extend(["-sourcepath", classpath([*roots, test_root])])
    argfile = work / "javac.args"
    quoted = ['"' + str(arg).replace(os.sep, "/") + '"' for arg in options + sources]
    argfile.write_text(os.linesep.join(quoted), encoding="utf-8")
    compile_log = work / "javac.log"
    code = run([javac, "-J-Xmx256m", "-J-XX:ActiveProcessorCount=1", "@" + str(argfile)], compile_log)
    if args.scope in {"shared", "shared-forge", "test-compile"}:
        errors = re.findall(r"^(.+?\.java):\d+: error:", compile_log.read_text(encoding="utf-8"), re.M)
        if code and not errors:
            print(compile_log.read_text(encoding="utf-8"))
            return code
        fixture = sum(any(word in Path(path).stem for word in ("Test", "Capture", "RingRuntimeFrameEvidence"))
                      for path in errors)
        print(f"{len(sources)} sources, {len(errors) - fixture} production-file and {fixture} fixture-file diagnostics")
        return code
    if code:
        print(compile_log.read_text(encoding="utf-8"))
        return code
    named = work / "tests-named.jar"
    mapped = work / "tests-target.jar"
    with zipfile.ZipFile(named, "x", zipfile.ZIP_DEFLATED) as archive:
        for path in out.rglob("*.class"):
            archive.write(path, path.relative_to(out))
    libs = jars["libraries"] + jars["junit"] + jars["asm"]
    cmd = [*jvm, "-jar", *jars["art"], "--input", named, "--output", mapped,
           "--map", mapping, "--threads", "1"]
    for jar in [signatures, *libs]:
        cmd.extend(["--lib", jar])
    code = run(cmd, work / "remap.log")
    if code:
        return code
    if args.scope == "shaders":
        shader_output = work / "patched"
        shader_output.mkdir()
        jvm.append(f"-Dringworld.shader.output={shader_output}")
        for path in jars["optional"]:
            mod = path.name.split("-")[0]
            jvm.append(f"-Dringworld.shader.{mod}={path}")
    if args.scope == "dh":
        dh = inputs / "DistantHorizons-3.3.3-1.20.1-fabric-forge.jar"
        if hashlib.sha256(dh.read_bytes()).hexdigest() != "a537a71171d935540b56b7598d0de2c106f6f5026336c713d89a1d9ea0ea14e3":
            raise ValueError(f"input checksum mismatch {dh}")
        libs.append(dh)
    cmd = [*jvm, "-cp", classpath([mapped, client, REPO / "src/client/resources", REPO / "src/test/resources", *libs]), "org.junit.platform.console.ConsoleLauncher",
           "execute", "--disable-ansi-colors", "--details=summary", "--fail-if-no-tests"]
    for source in sources:
        name = (source.read_text(encoding="utf-8").split("package ", 1)[1].split(";", 1)[0]
                + "." + source.stem)
        cmd.extend(["-c", name])
    log = work / "junit.log"
    code = run(cmd, log)
    print(log.read_text(encoding="utf-8", errors="replace"))
    return code


if __name__ == "__main__":
    sys.exit(main())

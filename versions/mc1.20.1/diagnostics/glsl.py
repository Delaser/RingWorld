"""Link shipped 1.20.1 shader pairs and expanded Sodium/Embeddium terrain stages offline."""
import argparse
import hashlib
import itertools
import json
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
RESOURCES = HERE.parents[2] / "src/client/resources"


def expand(text, pattern, path_for, load, seen):
    def include(match):
        path = path_for(match.group(1))
        if path in seen:
            return ""
        seen.add(path)
        body = re.sub(r"(?m)^#version [^\n]+$", "", load(path))
        return expand(body, pattern, path_for, load, seen)
    return re.sub(pattern, include, text)


def asset(reference, folder):
    namespace, sep, path = reference.partition(":")
    if not sep:
        namespace, path = "minecraft", namespace
    return f"assets/{namespace}/shaders/{folder}{path}"


def reflected(output, section):
    details = output.split(section + " reflection:\n", 1)[1].split("\n\n", 1)[0]
    return set(re.findall(r"^([A-Za-z_]\w*):", details, re.M))


def link(compiler, work, name, stages):
    files = []
    for extension, source in zip(("vert", "frag"), stages):
        path = work / f"{name}.{extension}"
        path.write_text(source, encoding="utf-8")
        files.append(path)
    result = subprocess.run([compiler, "-l", "-q", *files], capture_output=True, text=True)
    (work / f"{name}.log").write_text(result.stdout + result.stderr, encoding="utf-8")
    if result.returncode:
        raise RuntimeError(f"{name} exited {result.returncode}. See {work / (name + '.log')}")
    return result.stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--compiler", required=True, type=Path, help="Khronos glslangValidator executable")
    parser.add_argument("--shaders", required=True, type=Path, help="successful check.py shaders evidence directory")
    args = parser.parse_args()
    evidence = args.shaders.resolve()
    inputs = evidence.parent
    compiler = args.compiler.resolve()
    inventory = json.loads((HERE / "inputs.json").read_text())
    work = Path(tempfile.mkdtemp(prefix="glsl-", dir=inputs))
    print("Evidence directory", work, flush=True)
    print("Compiler SHA-256", hashlib.sha256(compiler.read_bytes()).hexdigest())
    def pinned(record):
        path = inputs / record["path"]
        if hashlib.sha256(path.read_bytes()).hexdigest() != record["sha256"]:
            raise ValueError(f"input checksum mismatch {path}")
        return path
    client = next(record for record in inventory["target"] if record["path"] == "client.jar")
    with zipfile.ZipFile(pinned(client)) as vanilla:
        def load(path):
            override = RESOURCES / path
            return override.read_text(encoding="utf-8") if override.is_file() else vanilla.read(path).decode()
        descriptors = sorted(RESOURCES.glob("assets/*/shaders/core/*.json"))
        for path in descriptors:
            descriptor = json.loads(path.read_bytes())
            stages = []
            for key, extension in (("vertex", "vsh"), ("fragment", "fsh")):
                source = load(asset(descriptor[key] + "." + extension, "core/"))
                stages.append(expand(source, r"(?m)^[ \t]*#moj_import\s+<([^>]+)>",
                                     lambda ref: asset(ref, "include/"), load, set()))
            output = link(compiler, work, path.stem, stages)
            expected = {field["name"] for field in descriptor["uniforms"] + descriptor.get("samplers", [])}
            if reflected(output, "Uniform") != expected:
                raise ValueError(f"{path.stem} uniform/sampler mismatch")
            listed = set(descriptor["attributes"])
            declared = set(re.findall(r"(?m)^in\s+\w+\s+(\w+)\s*;", stages[0]))
            if declared != listed or not reflected(output, "Pipeline input") <= listed:
                raise ValueError(f"{path.stem} vertex attribute mismatch")
        print(len(descriptors), "core programs linked with matching uniforms, samplers and declared vertex layout")

    count = 0
    for mod in ("sodium", "embeddium"):
        record = next(item for item in inventory["optional"] if Path(item["path"]).name.startswith(mod + "-"))
        with zipfile.ZipFile(pinned(record)) as jar:
            def load(path):
                return jar.read(path).decode()
            expanded = [expand((evidence / "patched" / f"{mod}.{ext}").read_text(encoding="utf-8"),
                               r"(?m)^#import\s+<([^>]+)>", lambda ref: asset(ref, ""), load, set())
                        for ext in ("vsh", "fsh")]
            formats = ("compact",) if mod == "sodium" else ("compact", "ordinary")
            for fmt, fog, cutout in itertools.product(formats, (False, True), (False, True)):
                defines = []
                if fmt == "compact":
                    defines.append("USE_VERTEX_COMPRESSION")
                    if mod == "embeddium":
                        defines.extend(("VERT_POS_SCALE 4.8828125e-4", "VERT_POS_OFFSET -8.0",
                                        "VERT_TEX_SCALE 3.0517578e-5"))
                if fog: defines.append("USE_FOG")
                if cutout: defines.append("USE_FRAGMENT_DISCARD")
                block = "".join("#define " + value + "\n" for value in defines)
                stages = [source.replace("\n", "\n" + block, 1) for source in expanded]
                name = f"{mod}-{fmt}-fog{int(fog)}-cutout{int(cutout)}"
                output = link(compiler, work, name, stages)
                if not {"RingWorldLayout", "RingWorldLegacyProxyDrawn"} <= reflected(output, "Uniform"):
                    raise ValueError(f"{name} missing live projection or handoff")
                count += 1
    print(count, "optional terrain variants linked")


if __name__ == "__main__":
    main()

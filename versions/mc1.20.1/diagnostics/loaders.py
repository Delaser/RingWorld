"""Compile the 1.20.1 platform adapters independently after running check.py shared."""
import argparse
import hashlib
import io
import json
import os
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

sys.dont_write_bytecode = True
from check import HERE, REPO, classpath, run, verify_inputs

FABRIC_MODULES = ("api-base", "command-api-v2", "lifecycle-events-v1", "networking-api-v1", "rendering-v1")


def fabric_declarations(jvm, jars, files, inputs, work):
    # The five API modules refer to Minecraft classes in Fabric's intermediary namespace.
    named = {}
    for line in (inputs / "client.txt").read_text(encoding="utf-8").splitlines():
        if line.endswith(":") and " -> " in line and not line.startswith((" ", "#")):
            name, raw = line[:-1].split(" -> ")
            named[raw.replace(".", "/")] = name.replace(".", "/")
    with zipfile.ZipFile(files[1]) as mappings:
        tiny = mappings.read("mappings/mappings.tiny").decode().splitlines()
    if tiny[0].split() != ["tiny", "2", "0", "official", "intermediary"]:
        raise ValueError("unexpected intermediary mapping header")
    mapping = work / "named-to-intermediary.srg"
    with mapping.open("w", encoding="utf-8") as stream:
        for line in tiny[1:]:
            if line.startswith("c\t"):
                _, raw, intermediary = line.split("\t")
                if raw in named:
                    print("CL:", named[raw], intermediary, file=stream)
    combined = work / "fabric-modules.jar"
    with zipfile.ZipFile(files[0]) as bundle, zipfile.ZipFile(combined, "x") as output:
        for module in FABRIC_MODULES:
            path = f"META-INF/jars/fabric-{module}-0.92.12.jar"
            with zipfile.ZipFile(io.BytesIO(bundle.read(path))) as jar:
                for name in jar.namelist():
                    if name.endswith(".class"):
                        output.writestr(name, jar.read(name))
    declarations = work / "fabric-api-signatures.jar"
    subprocess.run([*jvm, "-cp", classpath(jars["asm"] + jars["srg"]), HERE / "TargetSignatures.java",
                    mapping, combined, declarations], check=True)
    return declarations


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--shared", type=Path, required=True, help="successful check.py shared evidence directory")
    parser.add_argument("--jdk", type=Path, required=True)
    parser.add_argument("--cache", type=Path, default=Path.home() / ".gradle/caches/modules-2/files-2.1")
    args = parser.parse_args()
    shared = args.shared.resolve()
    inputs = shared.parent
    jars = verify_inputs(inputs, args.cache)
    if not (shared / "classes/dev/ringworld/RingWorldMod.class").is_file():
        raise ValueError("expected compiled shared classes")
    jdk = args.jdk.resolve() / "bin"
    if not subprocess.check_output([jdk / "javac", "-version"], text=True).startswith("javac 17."):
        raise ValueError("expected Java 17")
    loader_jars = {}
    for group, records in json.loads((HERE / "loader-inputs.json").read_text()).items():
        loader_jars[group] = []
        for name, digest in records.items():
            path = inputs / "loaders" / name
            if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
                raise ValueError(f"input checksum mismatch {path}")
            loader_jars[group].append(path)
    work = Path(tempfile.mkdtemp(prefix="platforms-", dir=inputs))
    print("Evidence directory", work, flush=True)
    jvm = [jdk / "java", "-XX:ActiveProcessorCount=1", "-Xmx256m"]
    fabric = fabric_declarations(jvm, jars, loader_jars["fabric"], inputs, work)
    base = [shared / "classes", shared / "signatures.jar",
            *jars["libraries"], *jars["loader"], *jars["asm"], *jars["mixin"], *jars["annotations"]]
    for loader in ("fabric", "forge", "neoforge"):
        platform = "fabric" if loader == "fabric" else "forge"
        dependencies = [fabric] if platform == "fabric" else loader_jars[loader] + loader_jars["forge_common"]
        sources = sorted(path for root in (platform, platform + "Client")
                         for path in (REPO / "src/platform" / root / "java").rglob("*.java"))
        out = work / loader
        out.mkdir()
        options = ["--release", "17", "-proc:none", "-encoding", "UTF-8", "-classpath",
                   classpath(base + dependencies), "-d", str(out), *map(str, sources)]
        params = work / (loader + ".args")
        params.write_text("\n".join('"' + arg.replace(os.sep, "/") + '"' for arg in options), encoding="utf-8")
        code = run([jdk / "javac", "-J-Xmx256m", "-J-XX:ActiveProcessorCount=1", "@" + str(params)],
                   work / (loader + ".log"))
        print(loader, len(sources), "sources, javac exit", code, flush=True)
        if code:
            return code
    compiled = []
    for loader in ("forge", "neoforge"):
        root = work / loader
        compiled.append({str(path.relative_to(root)): hashlib.sha256(path.read_bytes()).hexdigest()
                         for path in root.rglob("*.class")})
    if not compiled[0] or compiled[0] != compiled[1]:
        raise ValueError("Forge-family adapter class files differ")
    (work / "forge-family.json").write_text(json.dumps(compiled[0], indent=2), encoding="utf-8")
    print(len(compiled[0]), "byte-identical Forge-family adapter classes")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

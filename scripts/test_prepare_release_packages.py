#!/usr/bin/env python3
"""Non-graphical tests for optional release-package assembly."""

from __future__ import annotations

import hashlib
import gzip
import io
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile


ROOT = Path(__file__).resolve().parents[1]
PREPARE = ROOT / "scripts" / "prepare_release_packages.py"
VERSION = "1.0.0+mc26.1.2"
FABRIC_API_VERSION = "0.155.2+26.1.2"
REVISION = "a" * 40

if str(ROOT / "scripts") not in sys.path:
    sys.path.insert(0, str(ROOT / "scripts"))
from prepare_release_packages import PackageError, _qualified_pins, load_staged_release  # noqa: E402
from scripts import test_prism_neoforge_component as prism_tests  # noqa: E402


def release_config(loader: str) -> dict:
    public_loader = "Fabric" if loader == "fabric" else "NeoForge"
    version = {
        "name": f"RingWorld 1.0 for Minecraft 26.1.2 ({public_loader})",
        "version_number": f"1.0.0-{loader}+mc26.1.2",
        "artifact_version": VERSION,
        "version_type": "release",
        "game_versions": ["26.1.2"],
        "loaders": [loader],
        "environment": "client_and_server",
        "dependencies": ([{"project_id": "P7dR8mSH", "dependency_type": "required"}]
                         if loader == "fabric" else []),
        "featured": True,
    }
    config = {
        "project": {"project_type": "mod", "client_side": "required", "server_side": "required",
                    "license_id": "MPL-2.0"},
        "version": version,
        "source": {"repository": "https://github.com/Delaser/RingWorld"},
    }
    if loader == "fabric":
        config["fabric"] = {
            "mod_id": "ringworld", "author": "Delaser",
            "homepage": "https://andwhatnotstudio.com/ringworld/", "environment": "*",
            "fabric_loader": ">=0.19.3", "minecraft": "26.1.2", "java": ">=25",
            "fabric_api": "*",
        }
    else:
        config["neoforge"] = {
            "mod_id": "ringworld", "author": "Delaser",
            "homepage": "https://modrinth.com/mod/ringworld", "minecraft": "26.1.2",
            "neoforge": "[26.1.2.87,)",
        }
    return config


class ReleasePackagePreparationTest(unittest.TestCase):
    def test_qualified_format_one_requires_explicit_validated_runtime_profile(self) -> None:
        manifest = ROOT / "config" / "minecraft-version-matrix-26.2.json"
        pins = _qualified_pins(manifest, "26.2-fabric", "fabric", ["26.2"])
        self.assertEqual(("26.2", "0.19.3", "0.158.0+26.2"),
                         (pins.minecraft, pins.fabric_loader, pins.fabric_api))
        self.assertIsNone(pins.neoforge)
        with self.assertRaisesRegex(PackageError, "another loader"):
            _qualified_pins(manifest, "26.2-neoforge", "fabric", ["26.2"])
        with self.assertRaisesRegex(PackageError, "invalid"):
            _qualified_pins(ROOT / "config" / "absent.json", "26.2-fabric", "fabric", ["26.2"])

    def test_qualified_26_1_x_uses_only_the_selected_loader_pins(self) -> None:
        manifest = ROOT / "config" / "minecraft-version-matrix.json"
        fabric = _qualified_pins(manifest, "26.1.2-fabric", "fabric", ["26.1", "26.1.1", "26.1.2"])
        self.assertEqual(("26.1.2", "0.19.3", "0.155.2+26.1.2"),
                         (fabric.minecraft, fabric.fabric_loader, fabric.fabric_api))
        self.assertIsNone(fabric.neoforge)
        self.assertTrue(fabric.managed_profile)
        neoforge = _qualified_pins(manifest, "26.1.2-neoforge", "neoforge", ["26.1", "26.1.1", "26.1.2"])
        self.assertEqual(("26.1.2", "26.1.2.87"), (neoforge.minecraft, neoforge.neoforge))
        self.assertIsNone(neoforge.fabric_loader)
        self.assertIsNone(neoforge.fabric_api)
        self.assertTrue(neoforge.managed_profile)

    def test_qualified_runtime_requires_its_selected_loader_pin(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            versions = ["26.1", "26.1.1", "26.1.2"]
            for cell_id, loader, missing_name in (
                ("26.1.2-fabric", "fabric", "Fabric API"),
                ("26.1.2-neoforge", "neoforge", "NeoForge"),
            ):
                with self.subTest(cell=cell_id):
                    matrix = json.loads((ROOT / "config" / "minecraft-version-matrix.json").read_text())
                    cells = {cell["id"]: cell for cell in matrix["cells"]}
                    dependencies = cells[cell_id]["dependencies"]
                    missing = next(item for item in dependencies if item["name"] == missing_name)
                    dependencies.remove(missing)
                    path = temporary / f"missing-{loader}.json"
                    path.write_text(json.dumps(matrix), encoding="utf-8")
                    with self.assertRaises(PackageError) as rejected:
                        _qualified_pins(path, cell_id, loader, versions)
                    self.assertIn(f"missing build inputs: {missing['coordinate']}", str(rejected.exception))

                    # Also exercise package selection after paired coordinate validation succeeds.
                    dependencies.append(missing)
                    for cell in matrix["cells"]:
                        if cell["minecraft"]["version"] == "26.1.2":
                            for item in cell["dependencies"]:
                                if item["coordinate"] == missing["coordinate"]:
                                    item["name"] = "Unrecognised dependency"
                    path.write_text(json.dumps(matrix), encoding="utf-8")
                    with self.assertRaisesRegex(PackageError, f"missing {missing_name} pin"):
                        _qualified_pins(path, cell_id, loader, versions)

    def test_qualified_format_one_rejects_missing_runtime_profile_stale_hash_and_credentials(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            stage = temporary / "qualified" / "fabric"
            stage.mkdir(parents=True)
            staged = stage / jar.name
            shutil.copy2(jar, staged)
            payload = staged.read_bytes()
            record = {
                "format": 1, "generated": True, "loader": "fabric", "upload_file_only": True,
                "upload_file": staged.name, "size": len(payload),
                "hashes": {"sha256": hashlib.sha256(payload).hexdigest(), "sha512": hashlib.sha512(payload).hexdigest()},
                "artifact_version": VERSION, "release_label": "1.0", "game_versions": ["26.2"],
                "source": {"revision": REVISION, "url": f"https://github.com/Delaser/RingWorld/commit/{REVISION}"},
            }
            (stage.parent / ".ringworld-qualified-stage").write_text("generated\n", encoding="utf-8")
            manifest = stage / "STAGING-MANIFEST.json"
            manifest.write_text(json.dumps(record), encoding="utf-8")
            with self.assertRaisesRegex(PackageError, "requires --qualification-manifest"):
                load_staged_release(manifest, loader="fabric", expected_license=(ROOT / "LICENSE").read_bytes())
            staged.write_bytes(payload + b"stale")
            with self.assertRaisesRegex(PackageError, "sha256 does not match"):
                load_staged_release(manifest, loader="fabric", expected_license=(ROOT / "LICENSE").read_bytes(),
                                    qualification_manifest=ROOT / "config" / "minecraft-version-matrix-26.2.json",
                                    runtime_cell="26.2-fabric")
            instance.joinpath(".minecraft", "accounts.json").write_text('{"token":"never"}', encoding="utf-8")
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("forbidden credential/runtime path", result.stderr)

    def test_qualified_26_2_packages_generate_runtime_profiles_for_both_loaders(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            matrix = json.loads((ROOT / "config" / "minecraft-version-matrix-26.2.json").read_text())
            installer = prism_tests.PrismNeoForgeComponentTest().fixture(temporary)
            fabric_api = temporary / "fabric-api-0.158.0+26.2.jar"
            self.make_jar(fabric_api, mod_id="fabric-api", version="0.158.0+26.2")
            pin = hashlib.sha256(fabric_api.read_bytes()).hexdigest()
            for cell in matrix["cells"]:
                if cell["loader"] == "neoforge":
                    cell["runtime_install"]["checksum"]["value"] = hashlib.sha256(installer.read_bytes()).hexdigest()
                for dependency in cell["dependencies"]:
                    if dependency["name"] == "Fabric API":
                        dependency["checksum"]["value"] = pin
            matrix_path = temporary / "matrix-26.2.json"
            matrix_path.write_text(json.dumps(matrix), encoding="utf-8")
            for loader, runtime_cell in (("fabric", "26.2-fabric"), ("neoforge", "26.2-neoforge")):
                with self.subTest(loader=loader):
                    jar = temporary / ("ringworld-1.1.0+mc26.2.jar" if loader == "fabric"
                                       else "ringworld-neoforge-1.1.0+mc26.2.jar")
                    minecraft_range = ">=26.2 <=26.2" if loader == "fabric" else "26.2,26.2"
                    self.make_jar(jar, mod_id="ringworld", loader=loader, version="1.1.0+mc26.2",
                                  minecraft=minecraft_range, neoforge_version="26.2.0.69", release_label="1.1",
                                  neoforge_range="[26.2.0.69,)" if loader == "neoforge" else None)
                    instance = self.make_instance(temporary / loader, loader=loader)
                    stage = self.make_qualified_stage(temporary / loader, jar, loader=loader)
                    result = self.run_prepare(temporary / loader, jar, fabric_api, instance, loader=loader,
                                              stage_manifest=stage, qualification_manifest=matrix_path,
                                              runtime_cell=runtime_cell,
                                              neoforge_installer=installer if loader == "neoforge" else None)
                    self.assertEqual(result.returncode, 0, result.stderr)
                    bundle = temporary / loader / "out" / (
                        f"RingWorld-1.1.0+mc26.2-{'Fabric' if loader == 'fabric' else 'NeoForge'}-Client-macOS-universal.zip"
                    )
                    with zipfile.ZipFile(bundle) as archive:
                        nested = zipfile.ZipFile(io.BytesIO(archive.read("RingWorld-Prism-Instance.zip")))
                        pack = json.loads(nested.read("mmc-pack.json"))
                        components = {item["uid"]: item["version"] for item in pack["components"]}
                        self.assertEqual("26.2", components["net.minecraft"])
                        self.assertEqual("0.19.3" if loader == "fabric" else "26.2.0.69",
                                         components["net.fabricmc.fabric-loader" if loader == "fabric" else "net.neoforged"])
                        package = json.loads(archive.read("PACKAGE-MANIFEST.json"))
                        self.assertEqual("26.2", package["minecraft"])
                        if loader == "neoforge":
                            component = nested.read("patches/net.neoforged.json")
                            self.assertEqual(component, archive.read("instance/patches/net.neoforged.json"))
                            self.assertEqual(hashlib.sha256(component).hexdigest(), package["prismComponent"]["sha256"])
                            self.assertEqual("26.2.0.69", json.loads(component)["version"])
                            self.assertNotIn("installer.jar", nested.namelist())
                        else:
                            self.assertNotIn("prismComponent", package)
                    server = temporary / loader / "out" / (
                        f"RingWorld-1.1.0+mc26.2-{'Fabric' if loader == 'fabric' else 'NeoForge'}-Server-Overlay.zip"
                    )
                    with zipfile.ZipFile(server) as archive:
                        self.assertIn("26.2", archive.read("DEPLOYMENT.md").decode("utf-8"))
                        self.assertIn("26.2", archive.read("server.properties.example").decode("utf-8"))

    def test_qualified_26_1_x_packages_accept_loader_specific_manifest_cells(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            matrix = json.loads((ROOT / "config" / "minecraft-version-matrix.json").read_text())
            fabric_api = temporary / "fabric-api-0.155.2+26.1.2.jar"
            self.make_jar(fabric_api, mod_id="fabric-api", version="0.155.2+26.1.2")
            for cell in matrix["cells"]:
                # Both projects resolve this input even when only one loader is packaged.
                if cell["minecraft"]["version"] == "26.1.2":
                    for dependency in cell["dependencies"]:
                        if dependency["name"] == "Fabric API":
                            dependency["checksum"]["value"] = hashlib.sha256(fabric_api.read_bytes()).hexdigest()
            matrix_path = temporary / "matrix-26.1.json"
            matrix_path.write_text(json.dumps(matrix), encoding="utf-8")
            versions = ["26.1", "26.1.1", "26.1.2"]
            for loader, runtime_cell in (("fabric", "26.1.2-fabric"), ("neoforge", "26.1.2-neoforge")):
                with self.subTest(loader=loader):
                    jar = temporary / loader / f"ringworld{'-neoforge' if loader == 'neoforge' else ''}-1.1.0+mc26.1.jar"
                    jar.parent.mkdir(parents=True)
                    self.make_jar(
                        jar, mod_id="ringworld", loader=loader, version="1.1.0+mc26.1",
                        minecraft=">=26.1 <=26.1.2" if loader == "fabric" else "26.1,26.1.2",
                        neoforge_version="26.1.2.87", release_label="1.1",
                        neoforge_range="[26.1.0.19-beta,)" if loader == "neoforge" else None,
                    )
                    instance = self.make_instance(temporary / loader, loader=loader)
                    stage = self.make_qualified_stage(
                        temporary / loader, jar, loader=loader, artifact_version="1.1.0+mc26.1",
                        game_versions=versions,
                    )
                    result = self.run_prepare(temporary / loader, jar, fabric_api, instance, loader=loader,
                                              stage_manifest=stage, qualification_manifest=matrix_path,
                                              runtime_cell=runtime_cell)
                    self.assertEqual(result.returncode, 0, result.stderr)

    def test_qualified_format_one_rejects_wrong_fabric_api_hash(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar = temporary / "ringworld-1.1.0+mc26.2.jar"
            self.make_jar(jar, mod_id="ringworld", version="1.1.0+mc26.2", minecraft=">=26.2 <=26.2",
                          release_label="1.1")
            fabric = temporary / "fabric-api-0.158.0+26.2.jar"
            self.make_jar(fabric, mod_id="fabric-api", version="0.158.0+26.2")
            instance = self.make_instance(temporary, loader="fabric")
            stage = self.make_qualified_stage(temporary, jar, loader="fabric")
            result = self.run_prepare(temporary, jar, fabric, instance, stage_manifest=stage,
                                      qualification_manifest=ROOT / "config" / "minecraft-version-matrix-26.2.json",
                                      runtime_cell="26.2-fabric")
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Fabric API SHA-256", result.stderr)

    def make_jar(
        self, path: Path, *, mod_id: str, license_id: str = "MPL-2.0",
        version: str = VERSION, compatibility_api: int = 1,
        loader: str = "fabric", minecraft: str = "26.1.2",
        fabric_api_version: str = FABRIC_API_VERSION, neoforge_version: str = "26.1.2.87",
        release_label: str = "1.0", neoforge_range: str | None = None,
    ) -> None:
        with zipfile.ZipFile(path, "w") as archive:
            if loader == "neoforge" and mod_id == "ringworld":
                archive.writestr(
                    "META-INF/neoforge.mods.toml",
                    f'license="{license_id}"\n\n[[mods]]\nmodId="ringworld"\n'
                    f'version="{version}"\nauthors="Delaser"\n'
                    'displayURL="https://modrinth.com/mod/ringworld"\n\n'
                    '[[mixins]]\nconfig="ringworld.mixins.json"\n\n'
                    '[[mixins]]\nconfig="ringworld.client.mixins.json"\n\n'
                    '[[dependencies.ringworld]]\nmodId="neoforge"\ntype="required"\n'
                    f'versionRange="{neoforge_range or "[" + neoforge_version + ",)"}"\n\n[[dependencies.ringworld]]\n'
                    f'modId="minecraft"\ntype="required"\nversionRange="[{minecraft}]"\n',
                )
                archive.writestr("LICENSE-RINGWORLD.txt", (ROOT / "LICENSE").read_bytes())
                archive.writestr("ringworld.mixins.json", "{}")
                archive.writestr("ringworld.client.mixins.json", "{}")
                archive.writestr(
                    "ringworld-build.properties",
                    f"artifactVersion={version}\nreleaseLabel={release_label}\n",
                )
                archive.writestr("dev/ringworld/RingWorld.class", b"compiled")
                return
            metadata: dict[str, object] = {"id": mod_id, "version": version}
            if mod_id == "ringworld":
                metadata.update({
                    "schemaVersion": 1, "authors": ["Delaser"],
                    "contact": {"homepage": "https://andwhatnotstudio.com/ringworld/"},
                    "license": license_id, "environment": "*",
                    "depends": {"fabricloader": ">=0.19.3", "minecraft": minecraft,
                                "java": ">=25", "fabric-api": "*"},
                })
                metadata["custom"] = {
                    "ringworld:compatibility_api": compatibility_api
                }
            archive.writestr("fabric.mod.json", json.dumps(metadata))
            if mod_id == "ringworld":
                archive.writestr("LICENSE-RINGWORLD.txt", (ROOT / "LICENSE").read_bytes())
                archive.writestr("ringworld.mixins.json", "{}")
                archive.writestr("ringworld.client.mixins.json", "{}")
                archive.writestr(
                    "ringworld-build.properties",
                    f"artifactVersion={version}\nreleaseLabel={release_label}\n",
                )
                archive.writestr("dev/ringworld/RingWorld.class", b"compiled")

    def make_stage_manifest(
        self, root: Path, jar: Path, *, loader: str, revision: str = REVISION,
    ) -> Path:
        stage = root / "stage" / loader
        stage.mkdir(parents=True, exist_ok=True)
        staged_jar = stage / jar.name
        shutil.copy2(jar, staged_jar)
        data = staged_jar.read_bytes()
        manifest = {
            "format": 2, "generated": True, "upload_file": staged_jar.name,
            "upload_file_only": True, "size": len(data),
            "hashes": {"sha256": hashlib.sha256(data).hexdigest(),
                       "sha512": hashlib.sha512(data).hexdigest()},
            "mod_id": "ringworld", "version": VERSION, "loader": loader,
            "public_version": release_config(loader)["version"]["version_number"],
            "public_name": release_config(loader)["version"]["name"],
            "game_version": "26.1.2", "environment": "client_and_server",
            "source": {"revision": revision,
                       "url": f"https://github.com/Delaser/RingWorld/commit/{revision}"},
            "release_config": release_config(loader),
            "publication_action": "manual_owner_authorization_required",
        }
        (stage / ".ringworld-modrinth-stage").write_text("generated\n", encoding="utf-8")
        path = stage / "STAGING-MANIFEST.json"
        path.write_text(json.dumps(manifest), encoding="utf-8")
        return path

    def make_instance(self, root: Path, *, loader: str = "fabric") -> Path:
        instance = root / "instance"
        (instance / ".minecraft" / "config").mkdir(parents=True)
        (instance / "mmc-pack.json").write_text(
            json.dumps({"components": [
                {"uid": "net.minecraft", "version": "26.1.2"},
                {
                    "uid": "net.fabricmc.fabric-loader" if loader == "fabric" else "net.neoforged",
                    "version": "0.19.3" if loader == "fabric" else "26.1.2.87",
                },
            ]}) + "\n",
            encoding="utf-8",
        )
        (instance / "instance.cfg").write_text(
            "name=RingWorld-Test\nAutomaticJava=true\nOverrideJavaLocation=false\n"
            "JoinServerOnLaunch=false\n",
            encoding="utf-8",
        )
        (instance / ".minecraft" / "config" / "ringworld.properties").write_text(
            "circumferenceBlocks=16384\nwidthBlocks=256\n", encoding="utf-8"
        )
        return instance

    def inputs(self, temporary: Path, *, loader: str = "fabric") -> tuple[Path, Path, Path]:
        temporary.mkdir(parents=True, exist_ok=True)
        jar = temporary / (f"ringworld-{VERSION}.jar" if loader == "fabric"
                           else f"ringworld-neoforge-{VERSION}.jar")
        fabric = temporary / "fabric-api-0.155.2+26.1.2.jar"
        self.make_jar(jar, mod_id="ringworld", loader=loader)
        self.make_jar(fabric, mod_id="fabric-api", version=FABRIC_API_VERSION)
        return jar, fabric, self.make_instance(temporary, loader=loader)

    def run_prepare(
        self, temporary: Path, jar: Path, fabric: Path, instance: Path,
        *, loader: str = "fabric", include_fabric_api: bool | None = None,
        output_name: str = "out", revision: str = REVISION, stage_manifest: Path | None = None,
        qualification_manifest: Path | None = None, runtime_cell: str | None = None,
        neoforge_installer: Path | None = None, server_template: Path | None = None,
    ) -> subprocess.CompletedProcess[str]:
        stage_manifest = stage_manifest or self.make_stage_manifest(
            temporary, jar, loader=loader, revision=revision,
        )
        command = [
            sys.executable,
            str(PREPARE),
            "--loader", loader,
            "--stage-manifest", str(stage_manifest),
        ]
        if qualification_manifest is not None:
            command += ["--qualification-manifest", str(qualification_manifest)]
        if runtime_cell is not None:
            command += ["--runtime-cell", runtime_cell]
        if neoforge_installer is not None:
            command += ["--neoforge-installer", str(neoforge_installer)]
        if server_template is not None:
            command += ["--server-template", str(server_template)]
        if include_fabric_api is None:
            include_fabric_api = loader == "fabric"
        if include_fabric_api:
            command += ["--fabric-api", str(fabric)]
        command += [
            "--instance-template", str(instance),
            "--output", str(temporary / output_name),
        ]
        return subprocess.run(
            command,
            cwd=ROOT,
            capture_output=True,
            text=True,
            check=False,
        )

    def make_qualified_stage(
        self, root: Path, jar: Path, *, loader: str, artifact_version: str = "1.1.0+mc26.2",
        game_versions: list[str] | None = None,
    ) -> Path:
        stage = root / "qualified" / loader
        stage.mkdir(parents=True, exist_ok=True)
        staged = stage / jar.name
        shutil.copy2(jar, staged)
        data = staged.read_bytes()
        record = {
            "format": 1, "generated": True, "loader": loader, "upload_file_only": True,
            "upload_file": staged.name, "size": len(data),
            "hashes": {"sha256": hashlib.sha256(data).hexdigest(), "sha512": hashlib.sha512(data).hexdigest()},
            "artifact_version": artifact_version, "release_label": "1.1",
            "game_versions": game_versions or ["26.2"],
            "source": {"revision": REVISION, "url": f"https://github.com/Delaser/RingWorld/commit/{REVISION}"},
        }
        (stage.parent / ".ringworld-qualified-stage").write_text("generated\n", encoding="utf-8")
        manifest = stage / "STAGING-MANIFEST.json"
        manifest.write_text(json.dumps(record), encoding="utf-8")
        return manifest

    def test_builds_reproducible_client_and_server_packages_without_web_content(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            server = temporary / "server-template"
            shutil.copytree(ROOT / "deploy" / "server", server)
            cache = server / "__pycache__"
            cache.mkdir(exist_ok=True)
            (cache / "rcon-send.cpython-312.pyc").write_bytes(b"first local cache")
            first = self.run_prepare(temporary, jar, fabric, instance, server_template=server)
            (cache / "rcon-send.cpython-312.pyc").write_bytes(b"changed local cache")
            (server / "rcon-send.pyo").write_bytes(b"another interpreter cache")
            second = self.run_prepare(temporary, jar, fabric, instance, output_name="out-again",
                                      server_template=server)
            self.assertEqual(first.returncode, 0, first.stderr)
            self.assertEqual(second.returncode, 0, second.stderr)

            output = temporary / "out"
            names = (
                f"RingWorld-{VERSION}-Fabric-Client-macOS-universal.zip",
                f"RingWorld-{VERSION}-Fabric-Client-Windows.zip",
                f"RingWorld-{VERSION}-Fabric-Server-Overlay.zip",
            )
            self.assertFalse((output / "web").exists())
            self.assertTrue((output / "SHA256SUMS.txt").is_file())
            release_manifest = json.loads((output / "RELEASE-MANIFEST.json").read_text())
            self.assertEqual(release_manifest["artifactVersion"], VERSION)
            self.assertEqual(release_manifest["publicVersion"],
                             "1.0.0-fabric+mc26.1.2")
            self.assertEqual(release_manifest["publicName"],
                             "RingWorld 1.0 for Minecraft 26.1.2 (Fabric)")
            self.assertEqual(release_manifest["sourceRevision"], REVISION)
            self.assertEqual(len(release_manifest["artifacts"]), 3)
            for name in names:
                self.assertEqual(
                    (output / name).read_bytes(),
                    (temporary / "out-again" / name).read_bytes(),
                )

            with zipfile.ZipFile(output / names[0]) as archive:
                contents = set(archive.namelist())
                self.assertIn("LICENSE", contents)
                self.assertIn("README-FIRST.txt", contents)
                self.assertIn("RingWorld-Prism-Instance.zip", contents)
                self.assertIn(f"instance/.minecraft/mods/ringworld-{VERSION}.jar", contents)
                self.assertNotIn("Launch RingWorld.bat", contents)
                manifest = json.loads(archive.read("PACKAGE-MANIFEST.json"))
                self.assertEqual(manifest["license"], "MPL-2.0")
                self.assertEqual(manifest["sourceRevision"], REVISION)

            with zipfile.ZipFile(output / names[1]) as archive:
                contents = set(archive.namelist())
                self.assertIn("Launch RingWorld.bat", contents)
                self.assertNotIn("Launch RingWorld.command", contents)
                self.assertIn("instance/.minecraft/servers.dat", contents)
                server_data = gzip.decompress(archive.read("instance/.minecraft/servers.dat"))
                self.assertIn(b"RingWorld Test Server", server_data)
                self.assertIn(b"andwhatnotstudio.com:25565", server_data)
                self.assertIn("RingWorld-Prism-Instance.zip", contents)
                with zipfile.ZipFile(io.BytesIO(archive.read("RingWorld-Prism-Instance.zip"))) as nested:
                    nested_server_data = gzip.decompress(nested.read(".minecraft/servers.dat"))
                    self.assertEqual(server_data, nested_server_data)
                manifest = json.loads(archive.read("PACKAGE-MANIFEST.json"))
                self.assertEqual(
                    {"name": "RingWorld Test Server", "address": "andwhatnotstudio.com:25565",
                     "autoJoin": False},
                    manifest["preconfiguredServer"],
                )

            with zipfile.ZipFile(output / names[2]) as archive:
                contents = set(archive.namelist())
                self.assertIn("LICENSE", contents)
                self.assertIn(f"mods/ringworld-{VERSION}.jar", contents)
                self.assertIn("config/ringworld.properties", contents)
                self.assertNotIn("RingWorld-Prism-Instance.zip", contents)
                self.assertIn("rcon-send.py", contents)
                self.assertFalse(any("__pycache__" in name or name.endswith((".pyc", ".pyo"))
                                     for name in contents))

    def test_builds_neoforge_packages_without_fabric_api(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary, loader="neoforge")
            result = self.run_prepare(temporary, jar, fabric, instance, loader="neoforge")
            repeat = self.run_prepare(
                temporary, jar, fabric, instance, loader="neoforge", output_name="out-again"
            )
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(repeat.returncode, 0, repeat.stderr)
            output = temporary / "out"
            names = (
                f"RingWorld-{VERSION}-NeoForge-Client-macOS-universal.zip",
                f"RingWorld-{VERSION}-NeoForge-Client-Windows.zip",
                f"RingWorld-{VERSION}-NeoForge-Server-Overlay.zip",
            )
            release_manifest = json.loads((output / "RELEASE-MANIFEST.json").read_text())
            self.assertEqual(release_manifest["loader"], "neoforge")
            self.assertEqual(release_manifest["artifactVersion"], VERSION)
            self.assertEqual(release_manifest["publicVersion"],
                             "1.0.0-neoforge+mc26.1.2")
            self.assertEqual(release_manifest["publicName"],
                             "RingWorld 1.0 for Minecraft 26.1.2 (NeoForge)")
            for name in names:
                self.assertTrue((output / name).is_file())
                self.assertEqual((output / name).read_bytes(),
                                 (temporary / "out-again" / name).read_bytes())
            with zipfile.ZipFile(output / names[0]) as archive:
                contents = set(archive.namelist())
                self.assertIn("RINGWORLD-LOADER.txt", contents)
                self.assertEqual("neoforge\n", archive.read("RINGWORLD-LOADER.txt").decode())
                self.assertIn(
                    f"instance/.minecraft/mods/ringworld-neoforge-{VERSION}.jar", contents
                )
                self.assertFalse(any("fabric-api-" in name for name in contents))
                pack = json.loads(archive.read("instance/mmc-pack.json"))
                components = {item["uid"]: item["version"] for item in pack["components"]}
                self.assertEqual("26.1.2.87", components["net.neoforged"])
                self.assertNotIn("net.fabricmc.fabric-loader", components)
                manifest = json.loads(archive.read("PACKAGE-MANIFEST.json"))
                self.assertEqual(manifest["loader"], "neoforge")
                self.assertNotIn("fabricApiJar", manifest)
            with zipfile.ZipFile(output / names[2]) as archive:
                contents = set(archive.namelist())
                self.assertFalse(any("fabric-api-" in name for name in contents))
                deployment = archive.read("DEPLOYMENT.md").decode("utf-8")
                service = archive.read("ringworld.service").decode("utf-8")
                self.assertIn("NeoForge", deployment)
                self.assertIn("neoforge-server-launch.jar", service)
                self.assertNotIn("ringworld-fabric.service", contents)

    def test_rejects_loader_jar_and_component_mismatches(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary, loader="neoforge")
            result = self.run_prepare(
                temporary, jar, fabric, instance, loader="neoforge", include_fabric_api=True
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("must not include --fabric-api", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary, loader="fabric")
            result = self.run_prepare(temporary, jar, fabric, instance, loader="neoforge")
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("missing META-INF/neoforge.mods.toml", result.stderr)

    def test_rejects_duplicate_or_opposite_prism_loader_components(self) -> None:
        for mutation, expected in (
            (lambda components: components.append(dict(components[1])), "duplicate Prism component UID"),
            (lambda components: components.append({"uid": "net.neoforged", "version": "26.1.2.87"}),
             "opposite loader component"),
        ):
            with self.subTest(expected=expected), tempfile.TemporaryDirectory() as directory:
                temporary = Path(directory)
                jar, fabric, instance = self.inputs(temporary)
                pack_path = instance / "mmc-pack.json"
                pack = json.loads(pack_path.read_text(encoding="utf-8"))
                mutation(pack["components"])
                pack_path.write_text(json.dumps(pack), encoding="utf-8")
                result = self.run_prepare(temporary, jar, fabric, instance)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(expected, result.stderr)

    def test_rejects_empty_and_malformed_or_decoy_staged_runtime_jars(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            with zipfile.ZipFile(jar, "w"):
                pass
            stage = self.make_stage_manifest(temporary, jar, loader="fabric")
            result = self.run_prepare(
                temporary, jar, fabric, instance, stage_manifest=stage,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("missing fabric.mod.json", result.stderr)

        for descriptor, expected in (
            ('license="MPL-2.0"\n[[mods]\n', "invalid META-INF/neoforge.mods.toml"),
            (
                'license="MPL-2.0"\n\n[[mods]]\nmodId="ringworld"\n'
                f'version="{VERSION}"\nauthors="Delaser"\n'
                'displayURL="https://modrinth.com/mod/ringworld"\n\n'
                '[[mods]]\nmodId="ringworld"\n'
                f'version="{VERSION}"\nauthors="Delaser"\n'
                'displayURL="https://modrinth.com/mod/ringworld"\n',
                "exactly one ringworld mod",
            ),
        ):
            with self.subTest(descriptor=expected), tempfile.TemporaryDirectory() as directory:
                temporary = Path(directory)
                jar, fabric, instance = self.inputs(temporary, loader="neoforge")
                with zipfile.ZipFile(jar, "w") as archive:
                    archive.writestr("META-INF/neoforge.mods.toml", descriptor)
                    archive.writestr("LICENSE-RINGWORLD.txt", (ROOT / "LICENSE").read_bytes())
                    archive.writestr("ringworld.mixins.json", "{}")
                    archive.writestr("ringworld.client.mixins.json", "{}")
                    archive.writestr(
                        "ringworld-build.properties",
                        f"artifactVersion={VERSION}\nreleaseLabel=1.0\n",
                    )
                    archive.writestr("dev/ringworld/RingWorld.class", b"compiled")
                stage = self.make_stage_manifest(temporary, jar, loader="neoforge")
                result = self.run_prepare(
                    temporary, jar, fabric, instance, loader="neoforge", stage_manifest=stage,
                )
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(expected, result.stderr)

    def test_rejects_staged_jar_hash_or_loader_provenance_mismatch(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            stage = self.make_stage_manifest(temporary, jar, loader="fabric")
            staged_jar = stage.parent / jar.name
            staged_jar.write_bytes(staged_jar.read_bytes() + b"tampered")
            result = self.run_prepare(
                temporary, jar, fabric, instance, stage_manifest=stage,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("sha256 does not match staging manifest", result.stderr)

            neo_jar, _, neo_instance = self.inputs(temporary / "neo", loader="neoforge")
            neo_stage = self.make_stage_manifest(temporary / "neo", neo_jar, loader="neoforge")
            result = self.run_prepare(
                temporary / "neo", neo_jar, fabric, neo_instance,
                loader="fabric", stage_manifest=neo_stage,
            )
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("staging manifest is for 'neoforge'", result.stderr)

    @unittest.skipIf(os.name == "nt", "POSIX launcher fixture")
    def test_mac_launcher_upgrade_preserves_existing_user_state(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertEqual(result.returncode, 0, result.stderr)
            bundle = temporary / "bundle"
            with zipfile.ZipFile(
                temporary / "out" / f"RingWorld-{VERSION}-Fabric-Client-macOS-universal.zip"
            ) as archive:
                archive.extractall(bundle)

            prism = bundle / ".launcher" / "macos" / "Prism Launcher.app" / "Contents" / "MacOS" / "prismlauncher"
            prism.parent.mkdir(parents=True)
            prism.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
            prism.chmod(0o755)
            launcher = bundle / "Launch RingWorld.command"
            launcher.chmod(0o755)
            # This fixture asserts the automatic-Java branch.  Do not let the
            # host's /usr/libexec/java_home make that branch machine-dependent.
            launcher.write_text(
                launcher.read_text(encoding="utf-8").replace(
                    'JAVA_HOME_25="$(/usr/libexec/java_home -v 25 2>/dev/null || true)"',
                    'JAVA_HOME_25="" # fixture isolates host Java discovery',
                ), encoding="utf-8",
            )
            home = temporary / "home"
            home.mkdir()
            environment = os.environ | {"HOME": str(home)}
            fresh = subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False,
                env=environment,
            )
            self.assertEqual(fresh.returncode, 0, fresh.stderr)

            installed = bundle / ".prism-data" / "instances" / "RingWorld-Test"
            mods = installed / ".minecraft" / "mods"
            self.assertTrue((mods / f"ringworld-{VERSION}.jar").is_file())
            fresh_config = (installed / "instance.cfg").read_text(encoding="utf-8")
            self.assertIn("AutomaticJava=true", fresh_config)
            self.assertIn("OverrideJavaLocation=false", fresh_config)
            self.assertIn("Prism will install or select it", fresh.stdout)
            (installed / ".minecraft" / "saves" / "sentinel").mkdir(parents=True)
            (installed / "mmc-pack.json").write_text("old\n", encoding="utf-8")
            (installed / "instance.cfg").write_text(
                "user-edited=true\nAutomaticJava=false\nOverrideJavaLocation=true\n"
                "JavaPath=/old/java-21/bin/java\n",
                encoding="utf-8",
            )
            (installed / ".minecraft" / "options.txt").write_text("keep=true\n", encoding="utf-8")
            config = installed / ".minecraft" / "config" / "ringworld.properties"
            config.write_text("widthBlocks=416\n", encoding="utf-8")
            (mods / "ringworld-old.jar").write_bytes(b"old")
            (mods / "ringworld-neoforge-old.jar").write_bytes(b"old")
            (mods / "fabric-api-old.jar").write_bytes(b"old")

            java25 = home / ".local" / "jdks" / "jdk-25-test" / "Contents" / "Home" / "bin" / "java"
            java25.parent.mkdir(parents=True)
            java25.write_text(
                "#!/bin/sh\necho 'openjdk version \"25.0.4\"' >&2\n",
                encoding="utf-8",
            )
            java25.chmod(0o755)

            launched = subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False,
                env=environment,
            )
            self.assertEqual(launched.returncode, 0, launched.stderr)
            self.assertTrue((mods / f"ringworld-{VERSION}.jar").is_file())
            self.assertFalse((mods / "ringworld-old.jar").exists())
            self.assertFalse((mods / "ringworld-neoforge-old.jar").exists())
            self.assertFalse((mods / "fabric-api-old.jar").exists())
            self.assertEqual(config.read_text(encoding="utf-8"), "widthBlocks=416\n")
            self.assertEqual(
                (installed / ".minecraft" / "options.txt").read_text(encoding="utf-8"),
                "keep=true\n",
            )
            self.assertTrue((installed / ".minecraft" / "saves" / "sentinel").is_dir())
            instance_config = (installed / "instance.cfg").read_text(encoding="utf-8")
            self.assertIn("user-edited=true", instance_config)
            self.assertIn("AutomaticJava=false", instance_config)
            self.assertIn("OverrideJavaLocation=true", instance_config)
            self.assertIn(f"JavaPath={java25}", instance_config)

    @unittest.skipIf(os.name == "nt", "POSIX launcher fixture")
    def test_mac_neoforge_launcher_uses_separate_instance(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary, loader="neoforge")
            result = self.run_prepare(temporary, jar, fabric, instance, loader="neoforge")
            self.assertEqual(result.returncode, 0, result.stderr)
            bundle = temporary / "bundle"
            with zipfile.ZipFile(
                temporary / "out" / f"RingWorld-{VERSION}-NeoForge-Client-macOS-universal.zip"
            ) as archive:
                archive.extractall(bundle)

            prism = bundle / ".launcher" / "macos" / "Prism Launcher.app" / "Contents" / "MacOS" / "prismlauncher"
            prism.parent.mkdir(parents=True)
            prism.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
            prism.chmod(0o755)
            launcher = bundle / "Launch RingWorld.command"
            launcher.chmod(0o755)
            home = temporary / "home"
            home.mkdir()
            environment = os.environ | {"HOME": str(home)}
            fresh = subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False, env=environment
            )
            self.assertEqual(fresh.returncode, 0, fresh.stderr)

            mods = bundle / ".prism-data" / "instances" / "RingWorld-NeoForge" / ".minecraft" / "mods"
            self.assertTrue((mods / f"ringworld-neoforge-{VERSION}.jar").is_file())
            self.assertFalse(any(mods.glob("fabric-api-*.jar")))
            (mods / "ringworld-neoforge-old.jar").write_bytes(b"old")
            (mods / "fabric-api-user-installed.jar").write_bytes(b"unrelated")
            upgraded = subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False, env=environment
            )
            self.assertEqual(upgraded.returncode, 0, upgraded.stderr)
            self.assertFalse((mods / "ringworld-neoforge-old.jar").exists())
            self.assertTrue((mods / "fabric-api-user-installed.jar").exists())
            self.assert_managed_patch_updates(bundle, mods.parent.parent, lambda: subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False, env=environment))

    def assert_managed_patch_updates(self, bundle, installed, launch):
        source = bundle / "instance"
        (source / "patches").mkdir(exist_ok=True)
        (installed / "patches").mkdir(exist_ok=True)
        unrelated = installed / "patches/user-addon.json"
        unrelated.write_text("keep", encoding="utf-8")
        owned = installed / "patches/net.neoforged.json"
        # An unowned custom loader patch is not deleted by packages without a fallback.
        owned.write_text("user-owned", encoding="utf-8")
        self.assertEqual(0, launch().returncode)
        self.assertEqual("user-owned", owned.read_text())
        marker = source / "ringworld-managed-neoforge-patch.txt"
        marker.write_text("managed", encoding="utf-8")
        for version in ("first", "second"):
            (source / "patches/net.neoforged.json").write_text(version, encoding="utf-8")
            self.assertEqual(0, launch().returncode)
            self.assertEqual(version, owned.read_text())
            self.assertEqual("keep", unrelated.read_text())
        marker.unlink()
        (source / "patches/net.neoforged.json").unlink()
        self.assertEqual(0, launch().returncode)
        self.assertFalse(owned.exists())
        self.assertFalse((installed / marker.name).exists())
        self.assertEqual("keep", unrelated.read_text())

    @unittest.skipIf(os.name == "nt", "POSIX launcher fixture")
    def test_mac_fabric_and_neoforge_packages_keep_separate_instances(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            fabric_root = temporary / "fabric-input"
            neoforge_root = temporary / "neoforge-input"
            fabric_root.mkdir()
            neoforge_root.mkdir()
            fabric_jar, fabric_api, fabric_instance = self.inputs(fabric_root)
            neo_jar, neo_api, neo_instance = self.inputs(neoforge_root, loader="neoforge")
            fabric_result = self.run_prepare(
                temporary, fabric_jar, fabric_api, fabric_instance, output_name="fabric-out"
            )
            neo_result = self.run_prepare(
                temporary, neo_jar, neo_api, neo_instance, loader="neoforge",
                output_name="neoforge-out",
            )
            self.assertEqual(fabric_result.returncode, 0, fabric_result.stderr)
            self.assertEqual(neo_result.returncode, 0, neo_result.stderr)

            bundle = temporary / "bundle"
            fabric_package = temporary / "fabric-out" / (
                f"RingWorld-{VERSION}-Fabric-Client-macOS-universal.zip"
            )
            neo_package = temporary / "neoforge-out" / (
                f"RingWorld-{VERSION}-NeoForge-Client-macOS-universal.zip"
            )
            with zipfile.ZipFile(fabric_package) as archive:
                archive.extractall(bundle)
            prism = (bundle / ".launcher" / "macos" / "Prism Launcher.app" /
                     "Contents" / "MacOS" / "prismlauncher")
            prism.parent.mkdir(parents=True)
            prism.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
            prism.chmod(0o755)
            home = temporary / "home"
            home.mkdir()
            environment = os.environ | {"HOME": str(home)}
            launcher = bundle / "Launch RingWorld.command"
            launcher.chmod(0o755)
            first = subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False, env=environment
            )
            self.assertEqual(first.returncode, 0, first.stderr)
            fabric_installed = bundle / ".prism-data" / "instances" / "RingWorld-Test"
            sentinel = fabric_installed / ".minecraft" / "mods" / "fabric-only-sentinel.jar"
            sentinel.write_bytes(b"preserve")

            with zipfile.ZipFile(neo_package) as archive:
                archive.extractall(bundle)
            launcher.chmod(0o755)
            second = subprocess.run(
                [str(launcher)], capture_output=True, text=True, check=False, env=environment
            )
            self.assertEqual(second.returncode, 0, second.stderr)
            neo_installed = bundle / ".prism-data" / "instances" / "RingWorld-NeoForge"
            self.assertTrue(sentinel.is_file())
            self.assertTrue((neo_installed / ".minecraft" / "mods" /
                             f"ringworld-neoforge-{VERSION}.jar").is_file())
            self.assertFalse(any((neo_installed / ".minecraft" / "mods").glob("fabric-api-*.jar")))

    def windows_fixture_launcher(self, bundle: Path) -> Path:
        # Production intentionally detaches Prism. Only the temporary test copy
        # waits for the harmless where.exe stand-in before Windows deletes it.
        source = (bundle / "Launch RingWorld.bat").read_text(encoding="utf-8")
        needle = 'start "" "!PRISM!" -d "%DATA%" -l "%INSTANCE_ID%"'
        self.assertEqual(1, source.count(needle))
        target = bundle / "Launch Fixture.bat"
        target.write_text(source.replace(needle, needle.replace('start "" ', 'start "" /wait ')),
                          encoding="utf-8")
        return target

    @unittest.skipUnless(os.name == "nt", "Windows launcher fixture")
    def test_windows_launcher_fresh_and_upgrade_preserve_existing_user_state(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertEqual(result.returncode, 0, result.stderr)
            bundle = temporary / "bundle"
            with zipfile.ZipFile(
                temporary / "out" / f"RingWorld-{VERSION}-Fabric-Client-Windows.zip"
            ) as archive:
                archive.extractall(bundle)

            prism = bundle / ".launcher" / "windows" / "prismlauncher.exe"
            prism.parent.mkdir(parents=True)
            shutil.copy2(shutil.which("where.exe"), prism)
            launcher = self.windows_fixture_launcher(bundle)
            fresh = subprocess.run(
                ["cmd.exe", "/d", "/c", str(launcher)],
                cwd=bundle, capture_output=True, text=True, check=False,
            )
            self.assertEqual(fresh.returncode, 0, fresh.stderr + fresh.stdout)

            installed = bundle / ".prism-data" / "instances" / "RingWorld-Test"
            mods = installed / ".minecraft" / "mods"
            self.assertTrue((mods / f"ringworld-{VERSION}.jar").is_file())
            (installed / ".minecraft" / "saves" / "sentinel").mkdir(parents=True)
            (installed / ".minecraft" / "options.txt").write_text(
                "keep=true\n", encoding="utf-8"
            )
            config = installed / ".minecraft" / "config" / "ringworld.properties"
            config.write_text("widthBlocks=416\n", encoding="utf-8")
            (mods / "ringworld-old.jar").write_bytes(b"old")
            (mods / "ringworld-neoforge-old.jar").write_bytes(b"old")
            (mods / "fabric-api-old.jar").write_bytes(b"old")

            upgraded = subprocess.run(
                ["cmd.exe", "/d", "/c", str(launcher)],
                cwd=bundle, capture_output=True, text=True, check=False,
            )
            self.assertEqual(upgraded.returncode, 0, upgraded.stderr + upgraded.stdout)
            self.assertFalse((mods / "ringworld-old.jar").exists())
            self.assertFalse((mods / "ringworld-neoforge-old.jar").exists())
            self.assertFalse((mods / "fabric-api-old.jar").exists())
            self.assertTrue((installed / ".minecraft" / "saves" / "sentinel").is_dir())
            self.assertEqual(config.read_text(encoding="utf-8"), "widthBlocks=416\n")
            self.assertEqual(
                (installed / ".minecraft" / "options.txt").read_text(encoding="utf-8"),
                "keep=true\n",
            )
            instance_config = (installed / "instance.cfg").read_text(encoding="utf-8")
            self.assertIn("AutomaticJava=true", instance_config)
            self.assertIn("OverrideJavaLocation=false", instance_config)

    @unittest.skipUnless(os.name == "nt", "Windows launcher fixture")
    def test_windows_neoforge_launcher_uses_separate_instance(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary, loader="neoforge")
            result = self.run_prepare(temporary, jar, fabric, instance, loader="neoforge")
            self.assertEqual(result.returncode, 0, result.stderr)
            bundle = temporary / "bundle"
            with zipfile.ZipFile(
                temporary / "out" / f"RingWorld-{VERSION}-NeoForge-Client-Windows.zip"
            ) as archive:
                archive.extractall(bundle)

            prism = bundle / ".launcher" / "windows" / "prismlauncher.exe"
            prism.parent.mkdir(parents=True)
            shutil.copy2(shutil.which("where.exe"), prism)
            launcher = self.windows_fixture_launcher(bundle)
            fresh = subprocess.run(
                ["cmd.exe", "/d", "/c", str(launcher)],
                cwd=bundle, capture_output=True, text=True, check=False,
            )
            self.assertEqual(fresh.returncode, 0, fresh.stderr + fresh.stdout)

            mods = bundle / ".prism-data" / "instances" / "RingWorld-NeoForge" / ".minecraft" / "mods"
            self.assertTrue((mods / f"ringworld-neoforge-{VERSION}.jar").is_file())
            self.assertFalse(any(mods.glob("fabric-api-*.jar")))
            (mods / "ringworld-neoforge-old.jar").write_bytes(b"old")
            (mods / "fabric-api-user-installed.jar").write_bytes(b"unrelated")
            upgraded = subprocess.run(
                ["cmd.exe", "/d", "/c", str(launcher)],
                cwd=bundle, capture_output=True, text=True, check=False,
            )
            self.assertEqual(upgraded.returncode, 0, upgraded.stderr + upgraded.stdout)
            self.assertFalse((mods / "ringworld-neoforge-old.jar").exists())
            self.assertTrue((mods / "fabric-api-user-installed.jar").exists())
            self.assert_managed_patch_updates(bundle, mods.parent.parent, lambda: subprocess.run(
                ["cmd.exe", "/d", "/c", str(launcher)], cwd=bundle,
                capture_output=True, text=True, check=False))

    def test_rejects_runtime_source_stale_licence_and_bad_revision(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            (instance / ".minecraft" / "saves" / "world").mkdir(parents=True)
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("forbidden runtime directory", result.stderr)
            self.assertFalse((temporary / "out").exists())

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            (instance / "notes.java").write_text("class DoNotShip {}", encoding="utf-8")
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("source artifact", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            self.make_jar(jar, mod_id="ringworld", license_id="MIT")
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("expected licence", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            result = self.run_prepare(temporary, jar, fabric, instance, revision="short")
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("full 40-character", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            (instance / "LICENSE-RINGWORLD.txt").write_bytes(b"stale")
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("stale LICENSE-RINGWORLD.txt", result.stderr)

    def test_rejects_stale_platform_versions_and_autojoin(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            self.make_jar(fabric, mod_id="fabric-api", version="0.1.0")
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("Fabric API version", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            pack = json.loads((instance / "mmc-pack.json").read_text(encoding="utf-8"))
            pack["components"][0]["version"] = "1.21.11"
            (instance / "mmc-pack.json").write_text(json.dumps(pack), encoding="utf-8")
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("net.minecraft version", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            config = instance / "instance.cfg"
            config.write_text(
                config.read_text(encoding="utf-8").replace(
                    "JoinServerOnLaunch=false", "JoinServerOnLaunch=true"
                ),
                encoding="utf-8",
            )
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("JoinServerOnLaunch=false", result.stderr)

        with tempfile.TemporaryDirectory() as directory:
            temporary = Path(directory)
            jar, fabric, instance = self.inputs(temporary)
            self.make_jar(jar, mod_id="ringworld", compatibility_api=0)
            result = self.run_prepare(temporary, jar, fabric, instance)
            self.assertNotEqual(result.returncode, 0)
            self.assertIn("custom.ringworld:compatibility_api", result.stderr)


if __name__ == "__main__":
    unittest.main()

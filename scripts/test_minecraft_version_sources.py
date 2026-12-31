"""Static contract tests for Gradle's reviewed Minecraft source-ABI layer."""
from __future__ import annotations

from pathlib import Path
import json
import math
import re
import unittest


ROOT = Path(__file__).resolve().parents[1]
VERSION_SOURCES = ROOT / "gradle" / "version-sources.gradle"
FABRIC_BUILD = ROOT / "build.gradle"
NEOFORGE_BUILD = ROOT / "neoforge" / "build.gradle"
VERSION_ROOT = ROOT / "src" / "versions"


def version_components(value: str) -> tuple[int, int, int]:
    if not re.fullmatch(r"[0-9]+\.[0-9]+(?:\.[0-9]+)?", value):
        raise ValueError(f"not a stable Minecraft version: {value}")
    components = [int(component) for component in value.split(".")]
    return tuple((components + [0, 0])[:3])


def selected_source_abi(target: str) -> str:
    target_components = version_components(target)
    candidates = sorted(
        (directory.name for directory in VERSION_ROOT.iterdir()
         if directory.is_dir() and version_components(directory.name) <= target_components),
        key=version_components,
    )
    if not candidates:
        raise ValueError("no reviewed source ABI")
    return candidates[-1]


def adapter_contract(path: Path) -> set[tuple[str, str, str]]:
    source = path.read_text(encoding="utf-8")
    return set(re.findall(
        r"public static ([\w<>?, .]+) (\w+)\(([^)]*)\)", source,
    ))


class MinecraftVersionSourcesTest(unittest.TestCase):
    def test_sodium_terrain_layout_follows_its_owner_in_each_abi(self):
        relative = "client/java/dev/ringworld/client/mixin/compat/SodiumPipelineBindingsMixin.java"
        for version, owner in (("26.3", "ShaderChunkRenderer"), ("26.4", "shader.SodiumTerrainPipelines")):
            source = (VERSION_ROOT / version / relative).read_text()
            self.assertIn(f'targets = "net.caffeinemc.mods.sodium.client.render.chunk.{owner}"', source)
            for binding in ("Globals", "RingWorld", "RingWorldSurface"):
                self.assertIn(f'withUniform("{binding}"', source)

    def test_26_4_registers_shared_chunk_and_locator_mixins(self):
        shared = ROOT / "src/main/resources"
        selected = VERSION_ROOT / "26.4/main/resources"
        common = json.loads((shared / "ringworld.mixins.json").read_text())
        port = json.loads((selected / "ringworld.mixins.json").read_text())
        self.assertEqual(port["plugin"], common["plugin"])
        self.assertEqual(set(port["mixins"]), set(common["mixins"]) | {
            "NoiseChunkHeightAccessor", "SurfaceExtensionsMixin",
            "NetherPortalMixin", "TorusPlayerTransferMixin", "TorusPortalSiteMixin"})
        client = json.loads((selected / "ringworld.client.mixins.json").read_text())
        self.assertIn("LocatorWaypointImageMixin", client["client"])

    def test_dripstone_model_and_collision_share_the_canonical_seed_on_all_abis(self):
        for abi in ("26.1", "26.2", "26.3", "26.4"):
            path = VERSION_ROOT / abi / "main/resources/ringworld.client.mixins.json"
            if not path.exists():
                path = ROOT / "src/main/resources/ringworld.client.mixins.json"
            registered = json.loads(path.read_text())["client"]
            for name in ("DripstoneShapeMixin", "DripstoneModelMixin", "compat.DripstoneRendererMixin"):
                self.assertEqual(registered.count(name), 1, (abi, name))
                source = ROOT / "src/client/java/dev/ringworld/client/mixin" / (name.replace(".", "/") + ".java")
                self.assertIn("ClientRingState.dripstoneOffsetPosition(state, position)", source.read_text())

        metadata = json.loads((ROOT / "src/main/resources/fabric.mod.json").read_text())
        self.assertIn({"config": "ringworld.indigo.mixins.json", "environment": "client"}, metadata["mixins"])
        indigo = ROOT / "src/platform/fabricClient/java/dev/ringworld/platform/fabric/mixin/IndigoDripstoneMixin.java"
        self.assertIn("ClientRingState.dripstoneOffsetPosition(state, position)", indigo.read_text())

    def test_axis_flight_registers_once_on_every_abi(self):
        for abi in ("26.1", "26.2", "26.3", "26.4"):
            for name, key, required in (
                ("ringworld.mixins.json", "mixins", ("AxisFlightServerMixin",)),
                ("ringworld.client.mixins.json", "client", (
                    "AxisFlightCameraMixin", "AxisFlightPlayerMixin", "AxisFlightMouseMixin")),
            ):
                path = VERSION_ROOT / abi / "main/resources" / name
                if not path.exists():
                    path = ROOT / "src/main/resources" / name
                registered = json.loads(path.read_text())[key]
                for mixin in required:
                    self.assertEqual(registered.count(mixin), 1, (abi, mixin))

    def test_axis_pair_counts_corrections_in_each_position_packet_handler(self):
        handlers = list((ROOT / "src").rglob("ClientPlayNetworkHandlerMixin.java"))
        self.assertTrue(handlers)
        for handler in handlers:
            source = handler.read_text()
            teleport = source.split("ringworld$logicalTeleport(", 1)[1].split("\n    }", 1)[0]
            self.assertEqual(teleport.count("AxisMultiplayerTestClient.positionPacket()"), 1, handler)
            self.assertLess(teleport.index("isSameThread()"), teleport.index("positionPacket()"))

    def test_26_4_worldgen_fixture_captures_the_chunk_noise_columns_before_carving(self):
        mixins = VERSION_ROOT / "26.4/main/java/dev/ringworld/mixin"
        surface = (mixins / "PeriodicSurfaceSystemMixin.java").read_text()
        capture = surface.index("RingMinecraftFixtureAccess.captureNoiseHeights")
        self.assertLess(surface.index('Boolean.getBoolean("ringworld.strongholdTest")'), capture)
        self.assertLess(capture, surface.index("builder.fillChunk("))
        self.assertIn("firstY + heights.ringworld$columnMaxY(x, z) + 1", surface)
        self.assertIn('@Invoker("getColumnMaxY")', (mixins / "NoiseChunkHeightAccessor.java").read_text())
        self.assertNotIn("captureNoiseHeights", (mixins / "NoiseChunkGeneratorMixin.java").read_text())

    def test_26_4_prepares_ring_even_when_vanilla_skips_its_flat_sky_occluder(self):
        sky = (VERSION_ROOT / "26.4/client/java/dev/ringworld/client/mixin/SkyRenderingMixin.java").read_text()
        # The stock 26.4 method returns early when hasSkyOccluder is false.
        # TAIL would miss that exit even with a complete network Atlas.
        self.assertRegex(sky, r'@Inject\(method = "prepare", at = @At\("(?:HEAD|RETURN)"\)\)\s+'
                              r'private void ringworld\$prepareSurface')

    def test_iris_terrain_uses_resolved_projection_in_both_vertex_adapters(self):
        for base in (ROOT / "src", VERSION_ROOT / "26.4"):
            adapter = (base / "client/java/dev/ringworld/client/mixin/compat/IrisPackTerrainProjection.java").read_text()
            self.assertIn("RingShaderContract.packProjection(projection)", adapter)
            self.assertNotIn("#define RingWorld", adapter)

    def test_26_4_defers_the_primary_atlas_before_render_binds_the_sky_view(self):
        base = VERSION_ROOT / "26.4/client/java/dev/ringworld/client"
        sky = (base / "mixin/SkyRenderingMixin.java").read_text()
        prepare = sky.split("void ringworld$prepareSurface(", 1)[1].split("ringworld$preparedSurface = Ring", 1)[0]
        self.assertIn("view.primary() ? client.gameRenderer.mainRenderTarget() : null", prepare)
        self.assertNotIn("improvedFog()", prepare)
        target = (base / "compat/IrisAtlasTarget.java").read_text()
        eligibility, schedule = target.split("boolean canDefer()", 1)[1].split("void schedule(", 1)
        self.assertNotIn("RingSkyView.current()", eligibility)
        self.assertIn("RingSkyView.current()", schedule.split("void clear(", 1)[0])
        self.assertIn("!view.primary()", schedule)

    def test_deferred_primary_atlas_advances_the_same_ultra_window(self):
        for root in (ROOT / "src", VERSION_ROOT / "26.3", VERSION_ROOT / "26.4"):
            source = (root / "client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java").read_text()
            with self.subTest(root=root):
                # Iris schedules the draw later. It still needs the primary camera's
                # window, but cannot reuse the ordinary projection for culling.
                self.assertIn("var hidden = view.primary() && !deferred", source)
                self.assertRegex(source, r"RingVoxelWindow.Draw voxels = !view\.primary\(\) \? null\s+"
                                         r": VOXELS\.prepare\(camera, modelView,")
                self.assertIn("deferred, voxels)", source)
        for version in ("26.1", "26.2", "26.3", "26.4"):
            gpu = (VERSION_ROOT / version / "client/java/dev/ringworld/client/render/RingSurfaceGpu.java").read_text()
            with self.subTest(version=version):
                self.assertIn("IrisAtlasTarget.schedule(", gpu)
                self.assertIn("for (var tile : voxels.tiles())", gpu)
                forwarded = "draw.accept(scene)" if version == "26.4" else "alternateUniforms, voxels))"
                self.assertIn(forwarded, gpu.split("IrisAtlasTarget.schedule(", 1)[1])

    def test_26_4_lit_atlas_layout_matches_the_current_pack_attachments(self):
        gpu = (VERSION_ROOT / "26.4/client/java/dev/ringworld/client/render/RingSurfaceGpu.java").read_text()
        self.assertIn("color.texture().getFormat()", gpu)
        self.assertIn("depth.texture().getFormat()", gpu)
        self.assertIn("litLayout(color, depth)", gpu)
        self.assertNotIn("RenderPassLayouts.COLOR_DEPTH", gpu)

    def test_private_uniform_bridge_is_present_in_every_selected_abi(self):
        # ABI selection adds one version directory, not all older directories.
        # Code shared by 26.1 and 26.2 must therefore live in shared sources.
        for relative in ("render/RingRenderUniforms.java", "mixin/RingDefaultUniformsMixin.java"):
            shared = ROOT / "src/client/java/dev/ringworld/client" / relative
            current = VERSION_ROOT / "26.3/client/java/dev/ringworld/client" / relative
            self.assertTrue(shared.is_file(), relative)
            self.assertTrue(current.is_file(), relative)
        for abi in ("26.1", "26.2", "26.3"):
            pipeline = VERSION_ROOT / abi / "client/java/dev/ringworld/client/mixin/RingPipelineUniformsMixin.java"
            self.assertTrue(pipeline.is_file(), abi)
        for config in (ROOT / "src/main/resources/ringworld.client.mixins.json",
                       VERSION_ROOT / "26.3/main/resources/ringworld.client.mixins.json"):
            text = config.read_text()
            self.assertIn('"RingDefaultUniformsMixin"', text)
            self.assertIn('"RingPipelineUniformsMixin"', text)

    def test_private_frame_publisher_does_not_replace_vanilla_globals(self):
        for prefix in (ROOT / "src", VERSION_ROOT / "26.3"):
            source = (prefix / "client/java/dev/ringworld/client/mixin/RingFrameUniformsMixin.java").read_text()
            self.assertIn("@Mixin(GameRenderer.class)", source)
            self.assertIn('@Inject(method = "render", at = @At("HEAD"))', source)
            self.assertNotIn("GlobalSettingsUniform", source)
            self.assertNotIn("cancellable", source)
            self.assertIn("RingRenderUniforms.clear(ringworld$buffer)", source)
            self.assertIn("ringworld$buffer.close()", source)
            self.assertFalse((prefix / "client/resources/assets/minecraft/shaders/include/globals.glsl").exists())

    def test_atlas_renderer_logic_matches_across_gpu_package_abis(self):
        shared = (ROOT / "src/client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java").read_text()
        current = (VERSION_ROOT / "26.3/client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java").read_text()
        # GPU package migration is the only supported difference. Compare the
        # complete logic so saved style/seed inputs cannot silently regress.
        current = current.replace("com.mojang.renderpearl.api", "com.mojang.blaze3d")
        self.assertEqual(shared, current)

    def test_selector_uses_the_newest_reviewed_abi_not_newer_than_target(self):
        self.assertEqual("26.1", selected_source_abi("26.1"))
        self.assertEqual("26.1", selected_source_abi("26.1.2"))
        self.assertEqual("26.2", selected_source_abi("26.2"))
        self.assertEqual("26.3", selected_source_abi("26.3"))
        self.assertEqual("26.3", selected_source_abi("26.3.1"))
        self.assertEqual("26.4", selected_source_abi("26.4.1"))
        with self.assertRaises(ValueError):
            selected_source_abi("26.4.1-rc4")
        with self.assertRaises(ValueError):
            selected_source_abi("26")

    def test_gradle_selector_remains_fail_closed_and_version_derived(self):
        source = VERSION_SOURCES.read_text(encoding="utf-8")
        self.assertIn("Version source selection requires a stable Minecraft version", source)
        self.assertIn("compare(components(it.name), target) <= 0", source)
        self.assertIn("No reviewed source ABI exists for the target version", source)
        self.assertIn("ringSourceAbiDirectory = candidates.last()", source)

    def test_common_client_helper_is_not_duplicated_and_adapters_match(self):
        shared_helper = ROOT / "src/client/java/dev/ringworld/client/RingMinecraftClientAccess.java"
        self.assertFalse(shared_helper.exists())
        adapters = [
            VERSION_ROOT / version / "client/java/dev/ringworld/client/RingMinecraftClientAccess.java"
            for version in ("26.1", "26.2", "26.3")
        ]
        self.assertTrue(all(adapter.is_file() for adapter in adapters))
        self.assertEqual(adapter_contract(adapters[0]), adapter_contract(adapters[1]))
        self.assertEqual(adapter_contract(adapters[0]), adapter_contract(adapters[2]))
        names = {name for _, name, _ in adapter_contract(adapters[0])}
        self.assertEqual(
            {"screen", "setScreen", "mainRenderTarget", "toastManager", "cameraEntity",
             "camera", "hideGui", "setGuiHidden", "invalidateChunks", "grabScreenshot", "maxTextureSize",
                 "showBackgroundReviewWindow", "createPreviewRandomState"},
            names,
        )

    def test_fixture_entity_registry_checks_created_instance_not_widened_type_metadata(self):
        registry = (ROOT / "src/main/java/dev/ringworld/server/RingWorldVanillaFixtureRegistries.java") \
                .read_text(encoding="utf-8")
        self.assertIn("createEntity(String path, Class<T> expectedClass", registry)
        self.assertIn("Entity entity = type.create(level, reason);", registry)
        self.assertIn("expectedClass.isInstance(entity)", registry)
        self.assertNotIn("type.getBaseClass()", registry)
        for relative in (
            "src/main/java/dev/ringworld/server/RingWorldMultiplayerTest.java",
            "src/main/java/dev/ringworld/server/RingWorldServer.java",
            "src/main/java/dev/ringworld/server/RingWorldExtendedMultiplayerTest.java",
            "src/client/java/dev/ringworld/client/CurvedObjectCaptureClient.java",
        ):
            self.assertIn("RingWorldVanillaFixtureRegistries.createEntity(",
                          (ROOT / relative).read_text(encoding="utf-8"))
        for source_root in (ROOT / "src/main/java", ROOT / "src/client/java"):
            for source in source_root.rglob("*.java"):
                text = source.read_text(encoding="utf-8")
                self.assertNotRegex(text, r"RingWorldVanillaFixtureRegistries\s*\.\s*entityType\(")

    def test_version_specific_mixins_are_owned_and_have_audited_targets(self):
        for version in ("26.1", "26.2"):
            client_root = VERSION_ROOT / version / "client/java/dev/ringworld/client/mixin"
            self.assertTrue((client_root / "GuiMixin.java").is_file())
            self.assertTrue((client_root / "LevelRendererMixin.java").is_file())
            self.assertTrue((client_root / "ChunkBuilderBuiltChunkMixin.java").is_file())
            main_root = VERSION_ROOT / version / "main/java/dev/ringworld/mixin"
            self.assertTrue((main_root / "SurfaceNoiseThresholdMixin.java").is_file())
            self.assertTrue((main_root / "DensityCoordinateConsumerMixin.java").is_file())
        self.assertFalse((ROOT / "src/client/java/dev/ringworld/client/mixin/GuiMixin.java").exists())
        self.assertFalse((ROOT / "src/client/java/dev/ringworld/client/mixin/LevelRendererMixin.java").exists())
        self.assertFalse((ROOT / "src/client/java/dev/ringworld/client/mixin/ChunkBuilderBuiltChunkMixin.java").exists())
        self.assertFalse((ROOT / "src/main/java/dev/ringworld/mixin/SurfaceNoiseThresholdMixin.java").exists())
        self.assertFalse((ROOT / "src/main/java/dev/ringworld/mixin/DensityCoordinateConsumerMixin.java").exists())
        chunk_region = (ROOT / "src/main/java/dev/ringworld/mixin/ChunkRegionMixin.java").read_text()
        self.assertIn("getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)", chunk_region)
        self.assertIn("nearestImageChunkX", chunk_region)
        self.assertIn(
            "WorldGenRegion;getChunk(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/chunk/ChunkAccess;",
            chunk_region,
        )

        threshold_26_1 = (VERSION_ROOT / "26.1/main/java/dev/ringworld/mixin/SurfaceNoiseThresholdMixin.java").read_text()
        threshold_26_2 = (VERSION_ROOT / "26.2/main/java/dev/ringworld/mixin/SurfaceNoiseThresholdMixin.java").read_text()
        self.assertIn("NoiseThresholdConditionSource$1NoiseThresholdCondition", threshold_26_1)
        self.assertIn('method = "compute"', threshold_26_1)
        self.assertIn("SurfaceRules$Context$1", threshold_26_2)
        self.assertIn("SurfaceRules$Context$2", threshold_26_2)
        self.assertIn('method = "getAsDouble"', threshold_26_2)

        density_26_1 = (VERSION_ROOT / "26.1/main/java/dev/ringworld/mixin/DensityCoordinateConsumerMixin.java").read_text()
        density_26_2 = (VERSION_ROOT / "26.2/main/java/dev/ringworld/mixin/DensityCoordinateConsumerMixin.java").read_text()
        self.assertIn("DensityFunctions$WeirdScaledSampler", density_26_1)
        self.assertNotIn("DensityFunctions$WeirdScaledSampler", density_26_2)

        readiness = (VERSION_ROOT / "26.2/client/java/dev/ringworld/client/mixin/ChunkBuilderBuiltChunkMixin.java").read_text()
        self.assertIn("@Mixin(SectionUpdateTracker.class)", readiness)
        self.assertIn("geometry.isExteriorChunkZ(SectionPos.z(sectionPos))", readiness)
        self.assertIn("return doesChunkExistAt(level, sectionPos)", readiness)


    def test_26_2_gpu_does_not_duplicate_inherited_dynamic_transforms(self):
        source = (VERSION_ROOT / "26.2/client/java/dev/ringworld/client/render/RingSurfaceGpu.java").read_text()
        self.assertIn("RenderPipelines.GUI_TEXTURED_SNIPPET", source)
        self.assertNotIn(".withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)", source)
        self.assertIn("pass.draw(count, 1, local, 0)", source)

    def test_fabric_and_neoforge_include_selected_java_and_resource_roots(self):
        fabric = FABRIC_BUILD.read_text(encoding="utf-8")
        neoforge = NEOFORGE_BUILD.read_text(encoding="utf-8")
        for build in (fabric, neoforge):
            for relative_path in ("main/java", "client/java", "main/resources", "client/resources"):
                self.assertRegex(
                    build,
                    rf"new File\((?:rootProject\.ext\.)?ringSourceAbiDirectory, ['\"]{relative_path}['\"]\)",
                )
        self.assertIn("apply from: 'gradle/version-sources.gradle'", fabric)
        self.assertIn("rootProject.ext.ringSourceAbiDirectory", neoforge)

    def test_gpu_depth_conventions_are_version_owned(self):
        paths = [VERSION_ROOT / version / "client/java/dev/ringworld/client/render/RingSurfaceGpu.java"
                 for version in ("26.1", "26.2")]
        old, new = (path.read_text() for path in paths)
        self.assertEqual(adapter_contract(paths[0]), adapter_contract(paths[1]))
        self.assertIn("new DepthStencilState(CompareOp.LESS_THAN_OR_EQUAL, true)", old)
        self.assertNotIn('withShaderDefine("RINGWORLD_REVERSED_DEPTH")', old)
        self.assertIn("new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true)", new)
        self.assertNotIn("CompareOp.LESS_THAN_OR_EQUAL", new)
        self.assertIn('withShaderDefine("RINGWORLD_REVERSED_DEPTH")', new)
        self.assertIn("isZZeroToOne() ? 0.0001F : -0.9999F", new)

    def test_clear_water_and_seabed_coverage(self):
        shared = ROOT / "src/client/resources/assets/ringworld/shaders"
        projection = (shared / "include/projection.glsl").read_text()
        material = (shared / "include/material.glsl").read_text()
        # A shallow view across a deep ocean must not advance the opacity ramp.
        self.assertIn("return vec2(length(relative), length(relative.xz));", projection)
        self.assertNotIn("rayScale", projection)
        self.assertIn("float matchedAlpha = mix(color.a, 1.0, waterMatch);", material)
        self.assertNotIn("waterOpacity", material)
        self.assertIn("color.a = matchedAlpha;", material)
        for shaders in (shared, VERSION_ROOT / "26.3/client/resources/assets/ringworld/shaders"):
            surface = (shaders / "core/ring_surface.fsh").read_text()
            self.assertRegex(surface, r"bool waterBacking = water && proxyAlpha < 1\.0\s+&& TextureMat\[3\]\.y > waterY;")
            self.assertIn("if (waterBacking && RingWorldRender.z <= 0.001) coverageAlpha = 1.0;", surface)
            self.assertIn("handoffDistance / (0.98 * RingWorldHandoff.x)", surface)
            self.assertIn("gl_FragDepth = mix(backDepth, surfaceDepth, proxyAlpha);", surface)

    def test_proxy_depth_coverage_retains_smooth_alpha(self):
        for resources, visibility in ((ROOT / "src/client/resources", "ChunkVisibility"),
                                      (VERSION_ROOT / "26.3/client/resources", "chunkVisibility")):
            shaders = resources / "assets/ringworld/shaders/core"
            proxy = (shaders / "ring_surface.fsh").read_text()
            live = (shaders / "terrain.fsh").read_text()
            self.assertIn(f"max({visibility}, RingWorldRender.z)", live)
            self.assertIn("gl_FragDepth = mix(0.0, surfaceDepth, proxyAlpha)", proxy)
            self.assertIn("gl_FragDepth = mix(1.0, surfaceDepth, proxyAlpha)", proxy)
            self.assertIn("float inverseW = gl_FragCoord.w", proxy)
            self.assertIn("TextureMat[0].w > 0.5 && !water && !replacement", proxy)
            self.assertIn("if (overlay) inverseW = ring_handoff_overlay_inverse_w", proxy)
            self.assertIn("float nativeDepth = depthMapping.x + depthMapping.y * inverseW", proxy)
            self.assertIn("float tailOffset = depthMapping.z * inverseW", proxy)
            self.assertIn("if (overlay) gl_FragDepth = surfaceDepth", proxy)
            self.assertNotIn("ring_dither_threshold", proxy)
            self.assertIn("ring_handoff_arrival_alpha(proxyAlpha, localDistance,", proxy)
            self.assertIn("waterBacking ? 1.0 : RingWorldRender.z", proxy)
            self.assertIn("? length(chartOffset) : intrinsicDistance", proxy)
            self.assertIn("if (coverageAlpha <= 0.001)", proxy)
            self.assertIn("mix(ring_handoff_edge_color(FogColor.rgb), litTerrain, reveal)", proxy)
            self.assertIn("mix(terrain, FogColor.rgb, fog * FogColor.a), coverageAlpha", proxy)

    def test_west_handoff_capture_uses_same_eye_and_direction_as_terrain(self):
        path = "dev/ringworld/client"
        capture = (ROOT / "src/client/java" / path / "RingProjectionCaptureClient.java").read_text()
        fabric = (ROOT / "src/platform/fabricClient/java" / path / "RingWorldClient.java").read_text()
        for driver in (capture, fabric):
            self.assertIn("RingProjectionCaptureClient.westHandoff(client, atlas, targetDistance)", driver)
            self.assertIn("setYRot(90.0F)", driver)
            self.assertNotIn("getX() + targetDistance", driver)
        self.assertIn("atlas.sample(eye.x - distance, eye.z)", capture)
        self.assertIn("-distance, height - eye.y", capture)

    def test_transition_shapes_share_coverage_limits(self):
        include = ROOT / "src/client/resources/assets/ringworld/shaders/include"
        material = (include / "material.glsl").read_text()
        self.assertRegex(material, r"proxyReveal = smoothstep\(\s*RingWorldHandoff.x,\s*RingWorldHandoff.y,")
        layers = (include / "surface_layers.glsl").read_text()
        band = (ROOT / "src/main/java/dev/ringworld/world/RingLayerBand.java").read_text()
        span = re.search(r"double MIN_SPAN = ([0-9.]+);", band)[1]
        self.assertEqual(float(span), 288.0)
        self.assertIn(f"float span = max({span}, RingWorldHandoff.y * 1.4 - start)", layers)
        for renderer in (ROOT / "src/client/java", VERSION_ROOT / "26.3/client/java",
                         VERSION_ROOT / "26.4/client/java"):
            source = (renderer / "dev/ringworld/client/render/RingSurfaceTextureRenderer.java").read_text()
            self.assertIn("new Vector4f(bandWidth,", source)
            self.assertIn("getEffectiveRenderDistance(), bandWidth)", source)
        self.assertIn("float outerRamp = 0.25 * (end - start)", layers)
        self.assertIn("smoothstep(end - outerRamp, end, distanceToEye)", layers)
        for resources in (ROOT / "src/client/resources", VERSION_ROOT / "26.3/client/resources"):
            proxy = (resources / "assets/ringworld/shaders/core/ring_surface.fsh").read_text()
            main = proxy[proxy.index("void main()"):]
            discard = main.index("discard;")
            self.assertLess(main.index("dFdx(surfaceUv)"), discard)
            self.assertLess(main.index("dFdy(wallUv)"), discard)
            self.assertLess(main.index("dFdx(surfacePoint)"), discard)
            self.assertLess(main.index("dFdy(surfacePoint)"), discard)
            self.assertIn("!water && !rimBridge && (!replacement || vertexColor.a > 0.0)", main)
            self.assertLess(discard, main.index("ring_surface_shade("))
            self.assertIn("mod(surfacePoint.x + ModelOffset.x * (period /", layers)
            self.assertLess(discard, main.index("filteredWall(wallUv, strip, wallDx, wallDy)"))
            self.assertLess(discard, main.index("textureGrad(Sampler0,"))
            self.assertIn("textureGrad(Sampler0, currentUv, dx, dy)", proxy)
            self.assertIn("currentUv = water ? surfaceUv", proxy)
            self.assertIn("previousUv = water ? surfaceUv", proxy)
            self.assertLess(proxy.index("if (ColorModulator.z < 1.0)"), proxy.index("textureGrad(Sampler1,"))
            self.assertEqual(1, proxy.count("textureGrad(Sampler1, previousUv, dx, dy)"))
            self.assertIn("mix(previous, sampled, max(ColorModulator.z, 0.0))", proxy)

    def test_rim_filter_retains_mips_and_strip_clamps(self):
        for resources in (ROOT / "src/client/resources", VERSION_ROOT / "26.3/client/resources"):
            shader = (resources / "assets/ringworld/shaders/core/ring_surface.fsh").read_text()
            wall = shader[shader.index("vec4 wallMip"):shader.index("void main()")].strip()
            self.assertIn("uv.y = clamp(uv.y, strip * 0.25 + halfTexel", wall)
            self.assertIn("(strip + 1.0) * 0.25 - halfTexel", wall)
            self.assertNotIn("fract(uv", wall)
            self.assertIn("if (footprint2 <= 1.0)", wall)
            self.assertIn("vec2(sqrt(footprint2)) / size", wall)
            self.assertIn("wallMip(ring_surface_filter(uv, size, span), strip, 0.0)", wall)
            self.assertIn("wallMip(uv, strip, low), wallMip(uv, strip, high)", wall)
            self.assertIn("crest ? surfacePoint.z : surfacePoint.y", shader)
            self.assertIn("max(width, crest ? span.z : span.y)", shader)

    def test_atlas_fragment_implementations_agree_after_abi_declarations(self):
        # Resource selection replaces the complete fragment shader on 26.3+.
        # Compare helpers and main, keeping ABI-specific bindings independent.
        def implementation(resources):
            path = resources / "assets/ringworld/shaders/core/ring_surface.fsh"
            shader = path.read_text()
            body = shader[shader.index("float smootherstep("):]
            return " ".join(re.sub(r"//[^\n]*", "", body).split())

        self.assertEqual(implementation(ROOT / "src/client/resources"),
                         implementation(VERSION_ROOT / "26.3/client/resources"))

    def test_surface_relief_retires_before_the_opposite_chart_and_subpixel_sampling(self):
        include = ROOT / "src/client/resources/assets/ringworld/shaders/include/surface_layers.glsl"
        layers = include.read_text()
        far, fraction = map(float, re.search(
            r"return min\(([0-9.]+), ([0-9.]+) \* float\(RingWorldLayout.y\)\);", layers).groups())
        for circumference in (1024, 2048, 4096, 16384, 32768):
            limit = min(far, fraction * circumference)
            self.assertGreater(limit, 192)
            self.assertLess(limit, circumference / 2)
        start, stop, scale = map(float, re.search(
            r"smoothstep\(([0-9.]+), ([0-9.]+), span\)\) \* ring_block_tone\(face \* ([0-9.]+)\)", layers).groups())
        self.assertLess(start, stop)
        self.assertLess(stop * scale, 1)
        self.assertIn("smoothstep(192.0, limit, distanceToEye)", layers)
        proxy = (include.parent.parent / "core/ring_surface.fsh").read_text()
        self.assertIn("handoffDistance < ring_surface_shade_limit()", proxy)

    def test_surface_draw_adapters_share_hidden_triangle_ranges(self):
        for version in ("26.1", "26.2", "26.3", "26.4"):
            adapter = (VERSION_ROOT / version / "client/java/dev/ringworld/client/render/RingSurfaceGpu.java").read_text()
            draw = adapter[adapter.index("private static void drawRange("):]
            self.assertLess(draw.index("RingSurfacePageBounds.nextVisible(hidden, first)"),
                            draw.index("RingSurfacePageBounds.visibleCount(hidden, first, end)"))
            self.assertIn("if (first >= end) break", draw)
            self.assertNotIn("hidden.get(index)", draw)

    def test_medium_ground_is_continuous_across_the_layer_band(self):
        # Both shader ABIs must move the same lattice before projection. A hard
        # fragment switch between different ground heights exposed sky in 1.5.
        for resources in (ROOT / "src/client/resources", VERSION_ROOT / "26.3/client/resources"):
            core = resources / "assets/ringworld/shaders/core"
            vertex = (core / "ring_surface.vsh").read_text()
            fragment = (core / "ring_surface.fsh").read_text()
            for shader in (vertex, fragment):
                self.assertIn("<ringworld:surface_layers.glsl>", shader)
            self.assertIn("float offset = 2.0 * floor(UV0.y * 0.5)", vertex)
            self.assertIn("float floorY = offset * 0.5 - sign(offset) * 2.0", vertex)
            self.assertLess(vertex.index("ring_layer_weight(distanceToEye)"),
                            vertex.index("ring_trial_position(point,"))
            self.assertNotIn("replacement != useLayers", fragment)
            # Even a constant 8.0 can interpolate a fraction below 8.0 on GL.
            threshold = float(re.search(r"bool replacement = surfaceUv.x > ([0-9.]+);", fragment)[1])
            self.assertGreater(threshold, 3.0)  # steep side + maximum U
            self.assertLess(threshold, 7.99999)
            self.assertIn("replacement ? ring_layer_weight(handoffDistance) : 1.0", fragment)
            self.assertIn("texCoord0 = vec2(8.0 + u, clamp(v, 0.0, 1.0))", vertex)
            self.assertIn("bool deck = UV0.y < -0.5", vertex)
            self.assertIn("float strength = replacement ? min(1.0, vertexColor.a) : 1.0", fragment)
            self.assertIn("vertexColor.a = underside ? -1.0 : deck ? 0.0 : 1.0", vertex)
            self.assertIn("dot(sampled.rgb, luma)", fragment)
            self.assertIn("vec4(vertexColor.rgb * shade, 0.0)", fragment)

    def test_underfoot_fallback_at_every_standard_render_distance(self):
        include = ROOT / "src/client/resources/assets/ringworld/shaders/include/handoff.glsl"
        shader = include.read_text()
        # Read the actual shader bounds so shifting either one into the native
        # footprint or beyond the regular handoff fails this regression.
        outer_cap = float(re.search(r"float outer = min\(([0-9.]+), RingWorldHandoff.z\);", shader)[1])
        inner_cap, fraction = map(float, re.search(
            r"float inner = min\(([0-9.]+), ([0-9.]+) \* outer\);", shader).groups())
        self.assertIn("mix(proxyAlpha, 1.0, fallback * smoothstep(inner, outer, horizontalDistance))",
                      shader)
        policy = (ROOT / "src/main/java/dev/ringworld/world/RingRenderProfile.java").read_text()
        start_factor = float(re.search(r"PROXY_FADE_START_FACTOR = ([0-9.]+)", policy)[1])
        for chunks in range(2, 33):
            with self.subTest(chunks=chunks):
                native_start = chunks * 16 * start_factor
                outer = min(outer_cap, native_start)
                inner = min(inner_cap, fraction * outer)
                self.assertGreaterEqual(inner, 16.0)
                self.assertLess(inner, outer)
                self.assertLessEqual(outer, min(native_start, 32.0))

    def test_tall_atlas_side_recedes_at_eye_height_inside_live_range(self):
        # A nearby detached block at Y 288 above a forest. The old varying
        # interpolated two positive distances even where the face met the eye.
        bottom, eye, top, horizontal = 78.0, 130.0, 289.0, 8.0
        distance = lambda height: max(horizontal, abs(height - eye))
        t = (eye - bottom) / (top - bottom)
        old = distance(bottom) * (1.0 - t) + distance(top) * t
        self.assertGreater(old, 3 * 16)
        self.assertEqual(distance(bottom + t * (top - bottom)), horizontal)
        self.assertGreater(distance(top), 3 * 16)
        self.assertGreater(distance(bottom), 3 * 16)

    def test_altitude_handoff_covers_terrain_below_native_vertical_range(self):
        shared = ROOT / "src/client/resources"
        v263 = VERSION_ROOT / "26.3/client/resources"
        v264 = VERSION_ROOT / "26.4/client/resources"
        # 26.4 replaces live terrain but inherits the 26.3 proxy shaders.
        for proxy, live in ((shared, shared), (v263, v263), (v263, v264)):
            proxy_vertex = (proxy / "assets/ringworld/shaders/core/ring_surface.vsh").read_text()
            proxy_fragment = (proxy / "assets/ringworld/shaders/core/ring_surface.fsh").read_text()
            live_vertex = (live / "assets/ringworld/shaders/core/terrain.vsh").read_text()
            live_fragment = (live / "assets/ringworld/shaders/core/terrain.fsh").read_text()
            self.assertIn("float cameraY = TextureMat[3].y", proxy_vertex)
            self.assertIn("ring_trial_position(point, TextureMat[3].xyz)", proxy_vertex)
            self.assertIn("TextureMat[3].y > waterY", proxy_fragment)
            self.assertIn("float worldY = RingWorldVertical.w - intrinsicHeight", proxy_vertex)
            self.assertNotIn("out float handoffDistance;", proxy_vertex)
            self.assertNotIn("in float handoffDistance;", proxy_fragment)
            self.assertIn("<ringworld:projection.glsl>", proxy_fragment)
            self.assertIn("float worldY = RingWorldVertical.w - intrinsicHeight;", proxy_fragment)
            self.assertIn("handoffDistance = ring_handoff_distance(intrinsicDistance, worldY - TextureMat[3].y)", proxy_fragment)
            self.assertRegex(proxy_fragment, r"RingWorldHandoff\.w,\s+handoffDistance")
            self.assertIn("ringHandoffDistance = ring_handoff_distance(ringIntrinsicDistance, vanillaPos.y)", live_vertex)
            self.assertIn("ringHandoffDistance = -1.0", live_vertex)
            self.assertIn("const float RING_FOG_DISTANCE_SCALE = 1.02", live_vertex)
            self.assertIn("sphericalVertexDistance = RING_FOG_DISTANCE_SCALE * max(", live_vertex)
            self.assertIn("length(vec2(intrinsicDistance, worldY - cameraY))", proxy_vertex)
            self.assertIn("surfaceFogDistance = max(straight, curved)", proxy_vertex)
            self.assertIn("ring_handoff_environment(handoffDistance, surfaceFogDistance,", proxy_fragment)
            fog = (shared / "assets/ringworld/shaders/include/handoff.glsl").read_text()
            self.assertIn("min(distance, edge)", fog)
            self.assertIn("1.02 * (capped + extra * (1.0 - smoothstep(edge, 2.0 * edge, distance)))", fog)
            self.assertRegex(live_fragment, r"ring_material_coverage\(color,\s+vertexColor,\s+texCoord0,\s+ringIntrinsicDistance,\s+ringHandoffDistance, ringWaterDistances\)")
            material = (ROOT / "src/client/resources/assets/ringworld/shaders/include/material.glsl").read_text()
            self.assertRegex(material, r"RingWorldHandoff\.y,\s+ringHandoffDistance")
            self.assertRegex(material, r"float waterMatch = ring_material_smootherstep\(RingWorldHandoff\.z, RingWorldHandoff\.x,\s+waterDistances\.x\)")
            # Atmospheric detail distance stays horizontal, including the X seam.
            self.assertIn("ringIntrinsicDistance = length(vanillaPos.xz)", live_vertex)
            self.assertIn("mod(vertexAngle - ModelOffset.x + TAU * 0.5, TAU) - TAU * 0.5", proxy_vertex)

        policy = (ROOT / "src/main/java/dev/ringworld/world/RingRenderProfile.java").read_text()
        proxy_end = float(re.search(r"PROXY_FADE_END_FACTOR = ([0-9.]+)", policy)[1])
        proxy_start = float(re.search(r"PROXY_FADE_START_FACTOR = ([0-9.]+)", policy)[1])
        for delta in (-1.5 * math.tau, -math.tau + 0.001, -0.001, 0.0, math.pi, math.tau - 0.001):
            wrapped = (delta + math.pi) % math.tau - math.pi
            self.assertAlmostEqual(abs(wrapped), abs(math.atan2(math.sin(delta), math.cos(delta))))
        for chunks in (2, 6, 10, 28):
            for camera_y in (130.0, 234.67834, 340.0, -100.0):
                camera_section = math.floor(camera_y / 16)
                # Nearest block faces excluded by native vertical traversal.
                for world_y in ((camera_section - chunks) * 16,
                                (camera_section + chunks + 1) * 16):
                    self.assertGreaterEqual(abs(world_y - camera_y), chunks * 16 * proxy_end)
        # The reported hole had zero horizontal coverage and full vertical coverage.
        self.assertLess(0.0, 160 * proxy_start)
        self.assertGreater(234.67834 - 63.0, 160 * proxy_end)
        # Ground-level coverage is unchanged when vertical separation is zero.
        for horizontal in (0.0, 100.0, 160.0):
            self.assertEqual(horizontal, math.hypot(horizontal, 0.0))

    def test_cloud_depth_tracks_ordered_atlas_tail(self):
        shared = ROOT / "src/client/resources/assets/ringworld/shaders"
        recent = VERSION_ROOT / "26.3/client/resources/assets/ringworld/shaders"
        for shader in (shared / "core/rendertype_clouds.vsh",
                       recent / "core/rendertype_clouds.vsh", recent / "core/clouds.vsh"):
            self.assertIn("if (ring_active()) gl_Position.z = ring_cloud_clip_z(gl_Position, ProjMat);",
                          shader.read_text())
        common = (shared / "include/projection.glsl").read_text()
        self.assertIn("float joinW = scale / (boundary - offset);", common)
        self.assertIn("return farZ * clip.w + (boundary - farZ) * joinW;", common)
        # Native NDC = offset + scale / w. Vary camera-forward distance
        # and test both depth conventions at and beyond the transition.
        for far_z, sign, near_z in ((1, -1, -1), (-1, 1, 1), (0, 1, 1)):
            for plane in (768, 2048, 4096):
                near = 0.05
                scale = (near_z - far_z) / (1 / near - 1 / plane)
                offset = far_z - scale / plane
                boundary = far_z + sign * .0001
                join = scale / (boundary - offset)
                def cloud(w):
                    if w <= join:
                        return offset + scale / w
                    return (far_z * w + (boundary - far_z) * join) / w
                def atlas(w):
                    return far_z + sign * max(sign * (offset + scale / w - far_z),
                                              .0001 * join / w)
                self.assertAlmostEqual(cloud(join), boundary)
                for w in (16, 160, join, join + 1, plane * .75, plane, 8192):
                    self.assertAlmostEqual(cloud(w), atlas(w))
                    self.assertGreater(sign * (cloud(w) - atlas(w + 12)), 0)
                    self.assertLess(sign * (cloud(w) - atlas(w - 12)), 0)

    def test_proxy_far_clamp_preserves_perspective_and_uses_backend_depth(self):
        shader = (ROOT / "src/client/resources/assets/ringworld/shaders/core/ring_surface.vsh").read_text()
        renderer = (ROOT / "src/client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java").read_text()
        self.assertIn("new Vector3f((float)cameraAngle, (float)camera.z, RingSurfaceGpu.farBackgroundDepth())", renderer)
        self.assertIn("if (gl_Position.w > 0.0)", shader)
        reversed_branch = shader.rsplit("#ifdef RINGWORLD_REVERSED_DEPTH", 1)[1].split("#else", 1)[0]
        self.assertIn("gl_Position.z = max(gl_Position.z, gl_Position.w * ModelOffset.z)", reversed_branch)
        self.assertNotRegex(reversed_branch, r"gl_Position\.[xyw]\s*=")
        self.assertIn("gl_Position.z = min(", shader)
        # The two supported reversed NDC ranges must keep far geometry just
        # inside their clip boundary without moving any nearer depth.
        for lower, far in ((-1.0, -0.9999), (0.0, 0.0001)):
            for w in (1.0, 512.0, 8000.0):
                self.assertGreater(max((lower - 0.1) * w, far * w) / w, lower)
                near = 0.8 * w
                self.assertEqual(near, max(near, far * w))


if __name__ == "__main__":
    unittest.main()

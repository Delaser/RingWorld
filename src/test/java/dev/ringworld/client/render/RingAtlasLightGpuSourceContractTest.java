package dev.ringworld.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Source-ABI guard for the shared 1.21.1 Atlas-light render path. */
class RingAtlasLightGpuSourceContractTest {
    private static final Path ROOT = findProjectRoot();

    @Test
    void completeAndPartialBuildsPackLightAndFilterChannelsIndependently()
            throws IOException {
        String renderer = read(
                "src/client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java");

        String pixels = read("src/main/java/dev/ringworld/world/RingSurfacePixels.java");
        String staging = read("src/client/java/dev/ringworld/client/render/RingSurfaceStaging.java");
        assertTrue(renderer.contains("owner.work.prepareDisplay("));
        assertTrue(pixels.contains("sample.blockLight() * 255.0 / 15.0"));
        assertTrue(pixels.contains("return light << 24 | rgb"));
        assertTrue(staging.contains("RingSurfaceLod.buildNextMipRgbLight("));
        assertTrue(staging.contains("RingSurfaceLod.swapRedBlue("));
    }

    @Test
    void shaderUsesAuthoredLightOnlyForWarmNightContribution() throws IOException {
        String shader = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.fsh");
        String descriptor = read(
                "src/client/resources/assets/ringworld/shaders/core/ring_surface.json");
        String globals = read(
                "src/client/java/dev/ringworld/client/mixin/GlobalSettingsMixin.java");

        assertTrue(shader.contains("uniform vec4 RingWorldAtlasLight"));
        assertTrue(shader.contains("float authoredLight = clamp(sampled.a"));
        assertTrue(shader.contains("float nightVisibility = 1.0 - smootherstep("));
        assertTrue(shader.contains("pow(lightCore, lightFalloff) * nightVisibility"));
        assertTrue(shader.contains("vec3 lampColor = vec3(1.00, 0.63, 0.28)"));
        assertTrue(shader.contains("sampled = vec4(wall.rgb, 0.0)"));
        assertTrue(shader.contains("if (waterBacking || fillAlpha > proxyAlpha)"));
        assertTrue(shader.contains("if (rimBridge && handoffDistance < RingWorldHandoff.y)"));
        assertTrue(shader.contains("mix(legacyProxyFadeStart, RingWorldHandoff.z, 0.35)"));
        assertTrue(shader.contains("mix(legacyProxyFadeStart, RingWorldHandoff.z, 0.70)"));
        assertTrue(shader.contains("smoothstep(restoreStart, restoreEnd, handoffDistance)"));
        assertTrue(shader.contains("mix(edgeColor, litTerrain, reveal), coverageAlpha)"));
        assertFalse(shader.contains("if (sampled.a == 0.0) discard"));
        assertFalse(shader.contains("proxyAlpha * sampled.a"));
        assertTrue(descriptor.contains("\"RingWorldAtlasLight\""));
        assertTrue(globals.contains("RingAtlasLightTuning.profile()"));
        assertTrue(globals.contains("set(shader, \"RingWorldAtlasLight\""));
    }

    @Test
    void interpolatedLayerTagsHaveMarginOnBothSides() throws IOException {
        String shader = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.fsh");
        // U varies through a whole texture width. Test both sides of each gap,
        // including the observed round-down of the constant replacement tag.
        for (int tag : new int[]{2, 8}) {
            float cutoff = tag - 0.5f;
            assertTrue(shader.contains("surfaceUv.x >= " + cutoff));
            assertTrue(Math.nextDown((float) tag) > cutoff);
            assertTrue(Math.nextUp((float) tag - 1) < cutoff);
        }
    }

    private static String read(String relative) throws IOException {
        return Files.readString(ROOT.resolve(relative)).replace("\r\n", "\n");
    }

    private static Path findProjectRoot() {
        Path candidate = Path.of("").toAbsolutePath();
        while (candidate != null) {
            if (Files.isDirectory(candidate.resolve(Path.of("src", "client", "java")))) {
                return candidate;
            }
            candidate = candidate.getParent();
        }
        throw new IllegalStateException("RingWorld project root is unavailable");
    }

    @Test
    void onlySettledWaterViewedFromAboveGetsTheCloserBacking() throws IOException {
        String shader = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.fsh")
                .replaceAll("\\s+", " ");
        assertTrue(shader.contains("bool water = surfaceUv.x < 0.0;"));
        assertTrue(shader.contains("bool waterBacking = water && proxyAlpha < 1.0 "
                + "&& RingWorldCamera.y > RingWorldVertical.w - intrinsicHeight;"));
        assertTrue(shader.contains("bool settledWater = waterBacking && RingWorldLegacyStreaming.x > 0.0;"));
        assertTrue(shader.contains("float coverageAlpha = settledWater ? 1.0 : fillAlpha; coverageAlpha *= capAlpha;"));
        assertTrue(shader.contains("float streamingDistance = 1.05 * RingWorldHandoff.y;"));
        assertTrue(shader.contains("float backingDistance = settledWater ? 0.98 * RingWorldHandoff.x : streamingDistance;"));
        assertTrue(shader.contains("min(1.0, handoffDistance / backingDistance)"));
        assertTrue(shader.contains("float behind = streamingDistance * RingWorldPreviewRim.y"));
    }

    @Test
    void waterColourConvergesBeforeTheUnderlayTakesDepth() throws IOException {
        String live = read("src/client/resources/assets/minecraft/shaders/core/ringworld_terrain_translucent.fsh");
        assertTrue(live.contains("float ramp = max(0.0, 2.0 * RingWorldHandoff.z - RingWorldHandoff.x)"));
        assertTrue(live.contains("ringSmootherstep(ramp, mix(ramp, RingWorldHandoff.z, 0.90), ringHandoffDistance)"));
        assertTrue(live.contains("RingWorldLegacyProxyDrawn > 0.5"));
        assertTrue(live.contains("ringWaterSprite(texCoord0, RingWorldWaterStill)"));
        assertTrue(live.contains("ringWaterSprite(texCoord0, RingWorldWaterFlow)"));
        assertTrue(live.contains("float matchedAlpha = mix(color.a, 1.0, matchWater);"));
        assertTrue(live.contains("color.a = matchedAlpha;"));
        assertFalse(live.contains("ringSmootherstep(RingWorldHandoff.z, RingWorldHandoff.x, ringHandoffDistance)"));
    }

    @Test
    void tallFacesUseFragmentHeightForTerrainHandoff() throws IOException {
        String vertex = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.vsh");
        String fragment = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.fsh");
        assertFalse(vertex.contains("handoffDistance"));
        assertFalse(fragment.contains("in float handoffDistance;"));
        assertTrue(fragment.contains("float worldY = RingWorldVertical.w - intrinsicHeight;"));
        assertTrue(fragment.contains("handoffDistance = length(vec2(intrinsicDistance, worldY - RingWorldCamera.y))"));

        // An Atlas side between ground and an isolated barrel. Both ends are
        // distant, but the pixel at eye level is only five blocks away.
        double t = (128.0 - 64.0) / (288.0 - 64.0);
        double height = 64.0 + t * (288.0 - 64.0);
        double oldDistance = (1 - t) * Math.hypot(5, 64 - 128) + t * Math.hypot(5, 288 - 128);
        assertTrue(oldDistance > 48);
        assertTrue(Math.hypot(5, height - 128) == 5);
    }
}

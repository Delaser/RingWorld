package dev.ringworld.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Source-ABI guard for the 1.20.1 Atlas-light render path. */
class RingAtlasLightGpuSourceContractTest {
    private static final Path ROOT = findProjectRoot();

    @Test
    void completeAndPartialBuildsPackLightAndFilterChannelsIndependently()
            throws IOException {
        String renderer = read(
                "src/client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java");

        assertTrue(renderer.contains("RingSurfaceLod.blockLightAlpha(sample.blockLight())"));
        assertTrue(renderer.contains("sample.present()"));
        assertTrue(renderer.contains("pixels[index] = blockLights[index] << 24 | shaded"));
        assertTrue(renderer.contains("RingSurfaceLod.buildNextMipRgbLight("));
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
        assertTrue(shader.contains("float fillAlpha = max(proxyAlpha, streamingProxyAlpha)"));
        assertTrue(shader.contains("float coverageAlpha = waterBacking ? 1.0 : fillAlpha"));
        assertTrue(shader.contains("if (waterBacking || fillAlpha > proxyAlpha)"));
        assertTrue(shader.contains("gl_FragDepth = mix(backDepth, surfaceDepth, proxyAlpha)"));
        assertTrue(shader.contains("mix(legacyProxyFadeStart, RingWorldHandoff.z, 0.8)"));
        assertTrue(shader.contains("smoothstep(restoreStart, RingWorldHandoff.z, handoffDistance)"));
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
        for (int tag : new int[]{2, 4, 8}) {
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
}

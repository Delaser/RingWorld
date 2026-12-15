package dev.ringworld.client.render;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Source-ABI guard for the 1.20.1 wall-appearance adapter. */
class RingWallAppearanceSourceContractTest {
    private static final Path ROOT = findProjectRoot();

    @Test
    void gpuAdapterCarriesEncodedArgbThroughPositionTextureColor() throws IOException {
        String gpu = read("src/client/java/dev/ringworld/client/render/RingSurfaceGpu.java");
        String renderer = read(
                "src/client/java/dev/ringworld/client/render/RingSurfaceTextureRenderer.java");

        assertTrue(gpu.contains("DefaultVertexFormat.POSITION_TEX_COLOR"));
        assertTrue(gpu.contains("int color = sideColor < 0 ? vertexArgb : 0xFF000000 | sideColor;"));
        assertTrue(gpu.contains("bytes.put((byte)(color >>> 16)).put((byte)(color >>> 8)).put((byte)color).put((byte)(255 - drop))"));
        assertTrue(renderer.contains("RingWallShaderStyle.encode("));
        assertTrue(renderer.contains("RingSurfaceGpu.packMesh("));
        assertTrue(renderer.contains("inputs.wallStyle()"));
        assertTrue(renderer.contains("RenderSystem.setShaderTexture(3,"));
        assertTrue(renderer.contains("RingWallTexture.buildMipmapped("));
    }

    @Test
    void shaderStylesOnlyWallMarkersAndLeavesTerrainSamplingUntinted() throws IOException {
        String vertex = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.vsh");
        String fragment = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.fsh");
        String descriptor = read("src/client/resources/assets/ringworld/shaders/core/ring_surface.json");

        assertTrue(vertex.contains("max(intrinsicDistance, abs(Position.y - RingWorldCamera.y))"));
        String drop = "point.y -= round((1.0 - Color.a) * 255.0);";
        assertTrue(vertex.contains(drop));
        assertTrue(vertex.indexOf(drop) == vertex.lastIndexOf(drop));
        assertTrue(vertex.indexOf(drop) < vertex.indexOf("point.y = mix(point.y, floorY, weight)"));
        assertTrue(fragment.contains("textureSize(Sampler1, 0)"));
        assertTrue(fragment.contains("textureGrad(Sampler0"));
        assertTrue(fragment.indexOf("dFdx(surfacePoint)") >= 0
                && fragment.indexOf("dFdx(surfacePoint)") < fragment.indexOf("discard;"));
        assertTrue(vertex.contains("intrinsicWidth = Position.z"));
        assertTrue(fragment.contains("uniform sampler2D Sampler3"));
        assertTrue(fragment.contains("uniform vec4 RingWorldVertical"));
        assertTrue(fragment.contains("bool rimBridge = texCoord0.y < 0.0 || texCoord0.y > 1.0"));
        assertTrue(fragment.contains("vec4 wall = filteredWall("));
        assertFalse(fragment.contains("weather * 0.35"),
                "rim palette colours must not receive an extra green decay tint");
        assertTrue(fragment.contains("sampled = vec4(vertexColor.rgb * shade, 0.0);"));
        assertTrue(fragment.contains("if (side) sampled.rgb = vertexColor.rgb * 0.85;"));
        assertFalse(fragment.contains("* vertexColor;"),
                "ordinary terrain must not be tinted by packed wall metadata");
        assertTrue(descriptor.contains("\"Sampler3\""));
        assertFalse(descriptor.contains("\"RingWorldWallStyle\""));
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

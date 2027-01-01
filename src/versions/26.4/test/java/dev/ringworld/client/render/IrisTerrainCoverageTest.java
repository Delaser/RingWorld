package dev.ringworld.client.render;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class IrisTerrainCoverageTest {
    private static final String VERTEX = "vec4 ringworldProjectLocal(vec4 local) { return local; }";
    private static final String FRAGMENT = "#version 460\nvoid main(void) { colour = foo(); }";

    private String material() throws IOException {
        try (var input = getClass().getClassLoader().getResourceAsStream(
                "assets/ringworld/shaders/include/material.glsl")) {
            assertNotNull(input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void onlySolidAndCutoutReceiveCoverage() {
        assertTrue(IrisTerrainCoverage.supported("sodium_terrain_solid"));
        assertTrue(IrisTerrainCoverage.supported("sodium_terrain_cutout"));
        assertFalse(IrisTerrainCoverage.supported("shadow_sodium_terrain_solid"));
        assertFalse(IrisTerrainCoverage.supported("sodium_terrain_translucent"));
        assertFalse(IrisTerrainCoverage.supported("sodium_terrain_other"));
    }

    @Test
    void handoffUsesFullLocalPositionAndSharedOrderedThreshold() throws IOException {
        var pair = IrisTerrainCoverage.pair(VERTEX, FRAGMENT, material());
        assertNotNull(pair);
        assertTrue(pair.vertex().contains("out vec3 ringworldCoveragePoint;"));
        assertTrue(pair.vertex().contains("ringworldCoveragePoint = local.xyz; return local;"));
        String fragment = pair.fragment();
        assertTrue(fragment.startsWith("#version 460\n"));
        assertTrue(fragment.contains("in vec3 ringworldCoveragePoint;"));
        assertTrue(fragment.contains("if (ringworldCoverageRange.x > 0.0)"));
        assertTrue(fragment.contains("max(length(ringworldCoveragePoint.xz), abs(ringworldCoveragePoint.y))"));
        assertTrue(fragment.contains("ring_material_dither_threshold(gl_FragCoord.xy)"));
        assertTrue(fragment.contains("(float(rank) + 0.5) / 64.0"));
        assertTrue(fragment.endsWith(" colour = foo(); }"));
        assertFalse(fragment.contains("RingWorldLayout"));
        assertFalse(fragment.contains("sampler2D"));
        assertNull(IrisTerrainCoverage.pair(pair.vertex(), pair.fragment(), material()));
    }

    @Test
    void unsupportedPairsPreserveTheEntireOriginalInterface() throws IOException {
        String material = material();
        assertNull(IrisTerrainCoverage.pair("", FRAGMENT, material));
        assertNull(IrisTerrainCoverage.pair(VERTEX, null, material));
        assertNull(IrisTerrainCoverage.pair(VERTEX, "void unrecognized() {}", material));
        assertNull(IrisTerrainCoverage.pair(VERTEX, FRAGMENT + FRAGMENT, material));
        assertNull(IrisTerrainCoverage.pair(VERTEX, FRAGMENT, ""));
        assertNull(IrisTerrainCoverage.pair(VERTEX, FRAGMENT, null));
        assertNull(IrisTerrainCoverage.pair(VERTEX, "layout(early_fragment_tests) in;" + FRAGMENT, material));
        assertNull(IrisTerrainCoverage.pair(VERTEX, "in vec3 ringworldCoveragePoint;" + FRAGMENT, material));
    }
}

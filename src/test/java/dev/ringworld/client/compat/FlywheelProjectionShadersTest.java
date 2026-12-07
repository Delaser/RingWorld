package dev.ringworld.client.compat;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlywheelProjectionShadersTest {
    @Test
    void geometryChangesAtClipOutputAfterTheEmbeddingAndLeavesLightingCoordinatesIntact() {
        var id = new ResourceLocation("flywheel", "internal/common.vert");
        String source = """
                void _flw_main() {
                    flw_vertexPos = _flw_modelMatrix * flw_vertexPos;
                    flw_distance = fogDistance(flw_vertexPos.xyz, flw_cameraPos, flw_fogShape);
                    gl_Position = flw_viewProjection * flw_vertexPos;
                }
                """;
        String patched = FlywheelProjectionShaders.patch(id, source);
        assertTrue(patched.indexOf("flw_vertexPos = _flw_modelMatrix") <
                patched.indexOf("ringworldFlywheelPosition(flw_vertexPos.xyz)"));
        assertFalse(patched.contains("flw_vertexPos = ringworld"));
        assertTrue(patched.contains("RingWorldLayout.x == 0 ? flw_vertexPos"));
        assertSame(patched, FlywheelProjectionShaders.patch(id, patched));
    }

    @Test
    void projectedBoundsReachBothTheFrustumAndTheDepthTest() {
        var id = new ResourceLocation("flywheel", "internal/indirect/cull.glsl");
        String source = """
                bool _flw_isVisible() {
                    transformBoundingSphere(_flw_matrices[matrixIndex].pose, center, radius);
                    bool isVisible = _flw_testSphere(center, radius);
                    transformBoundingSphere(flw_view, center, radius);
                }
                """;
        String patched = FlywheelProjectionShaders.patch(id, source);
        int projection = patched.indexOf("ringworldProjectSphere(center, radius);");
        assertTrue(projection > patched.indexOf("transformBoundingSphere(_flw_matrices"));
        assertTrue(projection < patched.indexOf("_flw_testSphere(center, radius)"));
        assertTrue(projection < patched.indexOf("transformBoundingSphere(flw_view"));
        assertSame(patched, FlywheelProjectionShaders.patch(id, patched));
        assertSame(source, FlywheelProjectionShaders.patch(id.withPath("light/flat.glsl"), source));
    }
}

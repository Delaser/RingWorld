package dev.ringworld.client.compat;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static dev.ringworld.client.compat.FlywheelProjectionShaders.Mode.*;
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
        String patched = FlywheelProjectionShaders.patch(id, source, ENTITY);
        assertTrue(patched.indexOf("flw_vertexPos = _flw_modelMatrix") <
                patched.indexOf("ringworldDrawPosition(flw_vertexPos.xyz)"));
        assertFalse(patched.contains("flw_vertexPos = ringworld"));
        assertTrue(patched.contains("RingWorldLayout.x == 0 ? flw_vertexPos"));
        assertSame(patched, FlywheelProjectionShaders.patch(id, patched, ENTITY));
    }

    @Test
    void indirectAndInstancingReadTheSameEntityPivotBeforeDrawingAnEmbeddedInstance() {
        var indirect = new ResourceLocation("flywheel", "internal/indirect/main.vert");
        String unpack = "_flw_unpackMatrices(_flw_matrices[draw.matrixIndex], _flw_modelMatrix, _flw_normalMatrix);";
        String source = "void main() {\n#ifdef FLW_EMBEDDED\n" + unpack + "\n#endif\n_flw_main();\n}";
        String patched = FlywheelProjectionShaders.patch(indirect, source, ENTITY);
        assertTrue(patched.contains("_flw_matrices[draw.matrixIndex].normalB.w"));
        assertTrue(patched.indexOf("ringworldEntityPivot =") < patched.indexOf("_flw_main()"));
        assertSame(patched, FlywheelProjectionShaders.patch(indirect, patched, ENTITY));
        assertSame(source, FlywheelProjectionShaders.patch(indirect, source, TERRAIN));

        var instancing = indirect.withPath("internal/instancing/main.vert");
        source = source.replace(unpack, "_flw_normalMatrix = _flw_normalMatrixUniform;");
        patched = FlywheelProjectionShaders.patch(instancing, source, ENTITY);
        assertTrue(patched.contains("uniform vec3 RingWorldEntityPivot;"));
        assertTrue(patched.contains("ringworldEntityPivot = RingWorldEntityPivot;"));
        assertSame(source, FlywheelProjectionShaders.patch(instancing, source, NONE));
    }

    @Test
    void aDifferentMatrixLayoutKeepsTheTerrainOnlyPathAvailable() {
        String matrix = "struct Matrices { mat4 pose; vec4 normalA; vec4 normalB; vec4 normalC; };"
                + "void _flw_unpackMatrices(in Matrices mats, out mat4 pose, out mat3 normal) {"
                + "pose = mats.pose; normal = mat3(mats.normalA.xyz, mats.normalB.xyz, mats.normalC.xyz); }";
        assertTrue(FlywheelProjectionShaders.standardMatrixLayout(matrix));
        assertFalse(FlywheelProjectionShaders.standardMatrixLayout(matrix.replace("normalA.xyz", "normalA.xyw")));
        var id = new ResourceLocation("flywheel", "internal/indirect/cull.glsl");
        String source = "bool _flw_isVisible() { bool isVisible = _flw_testSphere(center, radius); }";
        String terrain = FlywheelProjectionShaders.patch(id, source, TERRAIN);
        assertTrue(terrain.contains("ringworldProjectSphere(center, radius);"));
        assertFalse(terrain.contains("normalB.w"));
        assertTrue(FlywheelProjectionShaders.patch(id, source, ENTITY).contains("_flw_matrices[matrixIndex].normalB.w"));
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
        String patched = FlywheelProjectionShaders.patch(id, source, ENTITY);
        int projection = patched.indexOf("ringworldProjectSphere(center, radius);");
        assertTrue(projection > patched.indexOf("transformBoundingSphere(_flw_matrices"));
        assertTrue(projection < patched.indexOf("_flw_testSphere(center, radius)"));
        assertTrue(projection < patched.indexOf("transformBoundingSphere(flw_view"));
        assertSame(patched, FlywheelProjectionShaders.patch(id, patched, ENTITY));
        assertSame(source, FlywheelProjectionShaders.patch(id.withPath("light/flat.glsl"), source, ENTITY));
    }
}

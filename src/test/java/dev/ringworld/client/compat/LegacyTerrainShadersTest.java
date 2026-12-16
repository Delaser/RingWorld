package dev.ringworld.client.compat;

import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LegacyTerrainShadersTest {
    @Test
    void sodiumUsesActualPreFogColorAcrossCollectorVersions() {
        var id = ResourceLocation.fromNamespaceAndPath("sodium", "blocks/block_layer_opaque.fsh");
        for (String name : new String[]{"diffuseColor", "color", "material_2"}) {
            String source = "void main() {\n  vec4 " + name + " = vec4(1.0);\n"
                    + "  fragColor = _linearFog(" + name + ", distance, u_FogColor, start, end);\n}";
            String patched = LegacyTerrainShaders.sodium(id, source);
            assertTrue(patched.contains("ringProxyTone(" + name + ".rgb,"));
            assertSame(patched, LegacyTerrainShaders.sodium(id, patched));
            String expression = source.replace("_linearFog(" + name, "_linearFog(" + name + " * tint");
            assertSame(expression, LegacyTerrainShaders.sodium(id, expression));
        }
    }

    @Test
    void sodiumUsesTheRendererDecodedPositionAndBothRealDistanceMeasures() {
        var id = ResourceLocation.fromNamespaceAndPath("sodium", "blocks/block_layer_opaque.vsh");
        String source = "void main() {\n    vec3 position = _vert_position + translation;\n"
                + "    gl_Position = u_ProjectionMatrix * vec4(position, 1.0);\n}";
        String patched = LegacyTerrainShaders.sodium(id, source);
        int decode = patched.indexOf("_vert_position + translation;");
        int distances = patched.indexOf("vec2(length(position.xz), length(position))");
        int project = patched.indexOf("position = ringworldProjectLocal(position)");
        assertTrue(decode >= 0 && distances > decode && project > distances);
        assertSame(patched, LegacyTerrainShaders.sodium(id, patched));
        assertSame(source, LegacyTerrainShaders.sodium(id.withPath("include/chunk_vertex.glsl"), source));
    }

    @Test
    void irisLeavesOtherDecodersAloneAndWrapsThePackResultExactlyOnce() {
        String source = "vec4 getVertexPosition() { return vec4(_vert_position + translation, 1.0); }";
        String curved = LegacyTerrainShaders.iris(source);
        assertTrue(curved.contains("vec4 local = vec4(_vert_position + translation, 1.0);"));
        assertTrue(curved.contains("vec4(ringworldProjectLocal(local.xyz), local.w)"));
        assertSame(curved, LegacyTerrainShaders.iris(curved));
        assertSame("void main() {}", LegacyTerrainShaders.iris("void main() {}"));
        assertNull(LegacyTerrainShaders.iris(null));
    }
}

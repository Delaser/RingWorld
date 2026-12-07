package dev.ringworld.client.compat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Project the final instance position while retaining the intrinsic vertex for voxel lighting. */
public final class FlywheelProjectionShaders {
    private static final String CLIP = "gl_Position = flw_viewProjection * flw_vertexPos;";
    private static final String CULL = "bool isVisible = _flw_testSphere(center, radius);";
    private static final String POSITION = LegacyTerrainShaders.GEOMETRY + """
            vec3 ringworldFlywheelPosition(vec3 position) {
                vec3 eye = vec3(0.0, flw_cameraPos.y + float(flw_renderOrigin.y), 0.0);
                return flw_cameraPos + ring_project_position(eye + (position - flw_cameraPos), eye);
            }
            """;
    private static final String SPHERE = """
            float ringworldUnwrappedAngle(float dx, float y) {
                float circumference = float(RingWorldLayout.y);
                float tau = 6.28318530718;
                if (RingWorldDistortion.x < 0.5) return tau * dx / circumference;
                return ring_trial_angle(dx, y) + tau * floor(dx / circumference + 0.5);
            }
            void ringworldProjectSphere(inout vec3 center, inout float radius) {
                if (RingWorldLayout.x == 0) return;
                float dx = center.x - flw_cameraPos.x;
                float y = center.y + float(flw_renderOrigin.y);
                float theta = ringworldUnwrappedAngle(dx, y);
                // Angle increases in X and is monotone in height at fixed X.
                // Bound the unwrapped angular span over the entire input sphere.
                float angularSpan = 0.0;
                for (int i = -1; i <= 1; i += 2) {
                    for (int j = -1; j <= 1; j += 2) {
                        float angle = ringworldUnwrappedAngle(dx + float(i) * radius, y + float(j) * radius);
                        angularSpan = max(angularSpan, abs(angle - theta));
                    }
                }
                float reference = RingWorldDistortion.x > 0.5 ? RingWorldDistortion.w
                        : float(RingWorldLayout.y) / 6.28318530718;
                // Radial and Z displacements together cost at most the input radius.
                // The angular chord at the centre radius costs at most min(2, span) radii.
                radius += abs(reference + RingWorldVertical.x - y) * min(2.0, angularSpan) + 0.002;
                center = ringworldFlywheelPosition(center);
            }
            """;

    private FlywheelProjectionShaders() { }

    /** A resource pack can replace either stage. Select the draw and cull edits together. */
    public static boolean supported(ResourceManager manager) {
        for (String path : new String[]{"internal/common.vert", "internal/indirect/cull.glsl"}) {
            var id = new ResourceLocation("flywheel", path);
            try (var stream = manager.open(id.withPath("flywheel/" + path))) {
                String source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                if (patch(id, source) == source) return false;
            } catch (IOException ignored) {
                return false;
            }
        }
        return true;
    }

    public static String patch(ResourceLocation id, String source) {
        if (!id.getNamespace().equals("flywheel")) return source;
        return switch (id.getPath()) {
            case "internal/common.vert" -> insert(source, "void _flw_main(", POSITION, CLIP,
                    "gl_Position = flw_viewProjection * (RingWorldLayout.x == 0 ? flw_vertexPos"
                            + " : vec4(ringworldFlywheelPosition(flw_vertexPos.xyz), flw_vertexPos.w));");
            case "internal/indirect/cull.glsl" -> insert(source, "bool _flw_isVisible(", POSITION + SPHERE,
                    CULL, "ringworldProjectSphere(center, radius);\n    " + CULL);
            default -> source;
        };
    }

    private static String insert(String source, String function, String helper, String site, String replacement) {
        int main = source.indexOf(function);
        int at = source.indexOf(site, main);
        if (main < 0 || at < 0 || source.contains("ringworldFlywheelPosition")) return source;
        return source.substring(0, main) + helper + source.substring(main, at)
                + replacement + source.substring(at + site.length());
    }
}

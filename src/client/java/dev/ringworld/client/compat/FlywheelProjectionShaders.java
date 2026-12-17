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
                vec3 eye = vec3(0.0, flw_cameraPos.y + float(flw_renderOrigin.y), RingWorldLayout.x == 2 ? flw_cameraPos.z + float(flw_renderOrigin.z) : 0.0);
                return flw_cameraPos + ring_project_position(eye + (position - flw_cameraPos), eye);
            }
            """;
    private static final String RIGID = """
            vec3 ringworldRigidPosition(vec3 position, vec3 encodedPivot) {
                vec3 delta = vec3(encodedPivot.x, encodedPivot.y - sign(encodedPivot.y), encodedPivot.z);
                vec3 pivot = flw_cameraPos + delta;
                float angle = RingWorldDistortion.x > 0.5
                        ? ring_trial_angle(delta.x, pivot.y + float(flw_renderOrigin.y))
                        : 6.28318530718 * delta.x / float(RingWorldLayout.y);
                if (RingWorldLayout.x == 2) {
                    float k = ring_torus_curvature(flw_cameraPos.z + float(flw_renderOrigin.z)).x;
                    angle = atan(k * sign(delta.x) * max(0.0, abs(delta.x) - 6.0));
                }
                vec3 offset = position - pivot;
                float c = cos(angle), s = sin(angle);
                return ringworldFlywheelPosition(pivot)
                        + vec3(c * offset.x - s * offset.y, s * offset.x + c * offset.y, offset.z);
            }
            """;
    private static final String VERTEX = """
            #ifdef FLW_EMBEDDED
            vec3 ringworldEntityPivot;
            #endif
            vec3 ringworldDrawPosition(vec3 position) {
                #ifdef FLW_EMBEDDED
                if (ringworldEntityPivot.y != 0.0) return ringworldRigidPosition(position, ringworldEntityPivot);
                #endif
                return ringworldFlywheelPosition(position);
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
                if (RingWorldLayout.x == 2) {
                    center = ringworldFlywheelPosition(center);
                    radius *= 2.0;
                    return;
                }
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

    public enum Mode { NONE, TERRAIN, ENTITY }

    /** Preserve legacy terrain projection when a pack supplies a different matrix transport. */
    public static Mode select(ResourceManager manager) {
        boolean entityCullCompatible = true;
        try {
            for (String path : new String[]{"internal/common.vert", "internal/indirect/cull.glsl"}) {
                var id = new ResourceLocation("flywheel", path);
                String source = resource(manager, id);
                if (patch(id, source, Mode.TERRAIN) == source) return Mode.NONE;
                if (path.endsWith("cull.glsl")) {
                    entityCullCompatible = source.contains("uint matrixIndex = _flw_models[modelIndex].matrixIndex;")
                            && source.contains("transformBoundingSphere(_flw_matrices[matrixIndex].pose, center, radius);");
                }
            }
        } catch (IOException ignored) {
            return Mode.NONE;
        }
        if (!entityCullCompatible) return Mode.TERRAIN;
        try {
            for (String path : new String[]{"internal/instancing/main.vert", "internal/indirect/main.vert"}) {
                var id = new ResourceLocation("flywheel", path);
                String source = resource(manager, id);
                if (patch(id, source, Mode.ENTITY) == source) return Mode.TERRAIN;
            }
            String matrices = resource(manager, new ResourceLocation("flywheel", "internal/indirect/matrices.glsl"));
            return standardMatrixLayout(matrices) ? Mode.ENTITY : Mode.TERRAIN;
        } catch (IOException ignored) {
            return Mode.TERRAIN;
        }
    }

    private static String resource(ResourceManager manager, ResourceLocation id) throws IOException {
        try (var stream = manager.open(id.withPath("flywheel/" + id.getPath()))) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    static boolean standardMatrixLayout(String source) {
        String compact = source.replaceAll("\\s+", "");
        return compact.equals("structMatrices{mat4pose;vec4normalA;vec4normalB;vec4normalC;};"
                + "void_flw_unpackMatrices(inMatricesmats,outmat4pose,outmat3normal){"
                + "pose=mats.pose;normal=mat3(mats.normalA.xyz,mats.normalB.xyz,mats.normalC.xyz);}");
    }

    public static String patch(ResourceLocation id, String source, Mode mode) {
        if (mode == null || mode == Mode.NONE || !id.getNamespace().equals("flywheel")) return source;
        if (mode == Mode.TERRAIN) {
            return switch (id.getPath()) {
                case "internal/common.vert" -> insert(source, "void _flw_main(", POSITION, CLIP,
                        "gl_Position = flw_viewProjection * (RingWorldLayout.x == 0 ? flw_vertexPos"
                                + " : vec4(ringworldFlywheelPosition(flw_vertexPos.xyz), flw_vertexPos.w));");
                case "internal/indirect/cull.glsl" -> insert(source, "bool _flw_isVisible(", POSITION + SPHERE,
                        CULL, "ringworldProjectSphere(center, radius);\n    " + CULL);
                default -> source;
            };
        }
        return switch (id.getPath()) {
            case "internal/common.vert" -> insert(source, "void _flw_main(", POSITION + RIGID + VERTEX, CLIP,
                    "gl_Position = flw_viewProjection * (RingWorldLayout.x == 0 ? flw_vertexPos"
                            + " : vec4(ringworldDrawPosition(flw_vertexPos.xyz), flw_vertexPos.w));");
            case "internal/instancing/main.vert" -> insert(source, "void main()",
                    "#ifdef FLW_EMBEDDED\nuniform vec3 RingWorldEntityPivot;\n#endif\n",
                    "_flw_normalMatrix = _flw_normalMatrixUniform;",
                    "_flw_normalMatrix = _flw_normalMatrixUniform;\n    ringworldEntityPivot = RingWorldEntityPivot;");
            case "internal/indirect/main.vert" -> {
                String unpack = "_flw_unpackMatrices(_flw_matrices[draw.matrixIndex], _flw_modelMatrix, _flw_normalMatrix);";
                yield insert(source, "void main()", "", unpack, unpack + "\n    ringworldEntityPivot = "
                        + pivot("draw.matrixIndex") + ";");
            }
            case "internal/indirect/cull.glsl" -> insert(source, "bool _flw_isVisible(", POSITION + RIGID + SPHERE,
                    CULL, "if (RingWorldLayout.x != 0 && matrixIndex > 0u && _flw_matrices[matrixIndex].normalB.w != 0.0) {\n"
                            + "        center = ringworldRigidPosition(center, " + pivot("matrixIndex") + ");\n"
                            + "        radius += 0.002;\n"
                            + "    } else {\n        ringworldProjectSphere(center, radius);\n    }\n    " + CULL);
            default -> source;
        };
    }

    private static String insert(String source, String function, String helper, String site, String replacement) {
        int main = source.indexOf(function);
        int at = source.indexOf(site, main);
        if (main < 0 || at < 0 || source.contains("ringworldFlywheelPosition")
                || source.contains("ringworldEntityPivot =")) return source;
        return source.substring(0, main) + helper + source.substring(main, at)
                + replacement + source.substring(at + site.length());
    }

    private static String pivot(String index) {
        String matrix = "_flw_matrices[" + index + "].normal";
        return "vec3(" + matrix + "A.w," + matrix + "B.w," + matrix + "C.w)";
    }
}

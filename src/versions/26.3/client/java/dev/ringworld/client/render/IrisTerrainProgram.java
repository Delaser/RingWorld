package dev.ringworld.client.render;

import dev.ringworld.client.RingShaderSupport;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/** Decode only the position expression, keeping the pack's material-space coordinates intact. */
public record IrisTerrainProgram(String vertex, Matcher decode, String projection) {
    private static final Pattern DECODED = Pattern.compile(
            "\\bvec4\\s+getVertexPosition\\s*\\(\\s*\\)\\s*\\{\\s*return\\s+(vec4\\s*\\([^;]+\\))\\s*;\\s*\\}");
    private static boolean reportedDecoder;

    public static IrisTerrainProgram read(String vertex, String name) {
        RingShaderSupport.rendererDetected();
        if (vertex == null || vertex.contains("ring_project_position")
                || !(name.startsWith("sodium_terrain_") || name.startsWith("shadow_sodium_terrain_"))) return null;
        var decode = DECODED.matcher(vertex);
        if (!decode.find()) {
            if (!reportedDecoder) {
                reportedDecoder = true;
                com.mojang.logging.LogUtils.getLogger().warn(
                        "Unrecognized shader terrain position in {}. Ring curvature could be missing.", name);
            }
            return null;
        }
        var projection = include("projection.glsl");
        return projection == null ? null : new IrisTerrainProgram(vertex, decode, projection);
    }

    private static String include(String file) {
        var path = Identifier.fromNamespaceAndPath("ringworld", "shaders/include/" + file);
        try (var in = Minecraft.getInstance().getResourceManager().getResourceOrThrow(path).open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not load the RingWorld shader include {}", file, e);
            return null;
        }
    }

    public String curve(String resolvedProjection) {
        return vertex.substring(0, decode.start())
                + "vec4 ringworldProjectLocal(vec4 local);\n"
                + "vec4 getVertexPosition() { return ringworldProjectLocal(" + decode.group(1) + "); }"
                + vertex.substring(decode.end()) + "\n"
                + "uniform vec4 ringworldPackLayout;\nuniform vec4 ringworldPackDistortion;\n"
                + resolvedProjection + "\n"
                + "vec4 ringworldProjectLocal(vec4 local) { if (ringworldPackLayout.x"
                + " == 0.0) return local; vec3 eye=vec3(0.0,ringworldPackLayout.w,0.0);"
                + " return vec4(ring_project_position(local.xyz+eye,eye),local.w); }\n";
    }

    public static IrisTerrainCoverage coverage(String name, String vertex, String fragment) {
        return IrisTerrainCoverage.supported(name)
                ? IrisTerrainCoverage.pair(vertex, fragment, include("material.glsl")) : null;
    }
}

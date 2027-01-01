package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.ringworld.client.RingShaderSupport;
import dev.ringworld.client.render.IrisTerrainCoverage;
import dev.ringworld.client.render.RingShaderContract;

import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

@Mixin(value = ExtendedShader.class, remap = false)
abstract class IrisPackTerrainProjection {
    @Unique
    private static final Pattern ringworld$decoded =
            Pattern.compile(
                    "\\bvec4\\s+getVertexPosition\\s*\\(\\s*\\)\\s*\\{\\s*return\\s+(vec4\\s*\\([^;]+\\))\\s*;\\s*\\}");

    @Unique private static boolean ringworld$reportedDecoder;

    @Unique
    private static String ringworld$include(String file) {
        // A mixed-in class belongs to Iris on a modular loader. Resolve the actual RingWorld asset
        // through Minecraft.
        var path =
                net.minecraft.resources.Identifier.fromNamespaceAndPath(
                        "ringworld", "shaders/include/" + file);
        try (var in =
                net.minecraft.client.Minecraft.getInstance()
                        .getResourceManager()
                        .getResourceOrThrow(path)
                        .open()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not load the RingWorld shader include {}", file, e);
            return null;
        }
    }

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static java.util.Map<PatchShaderType, String> ringworld$stages(
            java.util.Map<PatchShaderType, String> stages,
            @Local(argsOnly = true) String name) {
        var key = PatchShaderType.VERTEX;
        String old = stages.get(key);
        String vertex = ringworld$curve(old, name);
        if (vertex == old) return stages;
        var copy = new java.util.EnumMap<>(stages);
        // Some Iris maps include null entries for all three intermediate stages.
        if (IrisTerrainCoverage.supported(name)
                && stages.get(PatchShaderType.GEOMETRY) == null
                && stages.get(PatchShaderType.TESS_CONTROL) == null
                && stages.get(PatchShaderType.TESS_EVAL) == null) {
            var pair = IrisTerrainCoverage.pair(vertex, stages.get(PatchShaderType.FRAGMENT),
                    ringworld$include("material.glsl"));
            if (pair != null) {
                vertex = pair.vertex();
                copy.put(PatchShaderType.FRAGMENT, pair.fragment());
            }
        }
        copy.put(key, vertex);
        return copy;
    }

    @Unique
    private static String ringworld$curve(String vertex, String name) {
        RingShaderSupport.rendererDetected();
        if ((name.startsWith("sodium_terrain_") || name.startsWith("shadow_sodium_terrain_"))
                && vertex != null) {
            var decode = ringworld$decoded.matcher(vertex);
            if (decode.find() && !vertex.contains("ring_project_position")) {
                String projection = ringworld$include("projection.glsl");
                if (projection == null) return vertex;
                String flat = decode.group(1);
                String decl = "vec4 ringworldProjectLocal(vec4 local);\n";
                // Retain the renderer's decoded position; the common RingWorld GLSL supplies the
                // curve.
                String replacement =
                        "vec4 getVertexPosition() { return ringworldProjectLocal(" + flat + "); }";
                String parameters =
                        "uniform vec4 ringworldPackLayout;\n"
                                + "uniform vec4 ringworldPackDistortion;\n";
                vertex =
                        vertex.substring(0, decode.start())
                                + decl
                                + replacement
                                + vertex.substring(decode.end())
                                + "\n"
                                + parameters
                                + RingShaderContract.packProjection(projection)
                                + "\n"
                                + "vec4 ringworldProjectLocal(vec4 local) { if (ringworldPackLayout.x"
                                + " == 0.0) return local; vec3 eye=vec3(0.0,ringworldPackLayout.w,0.0);"
                                + " return vec4(ring_project_position(local.xyz+eye,eye),local.w);"
                                + " }\n";
            } else if (!vertex.contains("ring_project_position") && !ringworld$reportedDecoder) {
                ringworld$reportedDecoder = true;
                com.mojang.logging.LogUtils.getLogger().warn("Unrecognized shader terrain position in {}. Ring curvature could be missing.", name);
            }
        }
        return vertex;
    }
}

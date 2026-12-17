package dev.ringworld.client.compat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** Adds projection after the renderer has decoded its own chunk vertex. */
public final class LegacyTerrainShaders {
    private static final Pattern POSITION = Pattern.compile("(?m)^\\h*vec3\\h+position\\h*=\\s*[^;{}#]+;");
    // Sodium 0.6 uses diffuseColor, 0.8 uses color. Follow the actual
    // unfogged input, and leave an unfamiliar expression untouched.
    private static final Pattern FOG_OUTPUT = Pattern.compile(
            "(?m)^\\h*fragColor\\h*=\\s*_linearFog\\s*\\(\\s*([a-zA-Z_]\\w*)\\s*,");
    private static final Pattern PACK_DECODER = Pattern.compile(
            "\\bvec4\\s+getVertexPosition\\s*\\(\\s*\\)\\s*\\{\\s*return\\s+(vec4\\s*\\([^;]+\\))\\s*;\\s*\\}");
    private static final String PROJECTION = """
            uniform ivec4 RingWorldLayout;
            uniform vec4 RingWorldVertical;
            uniform vec4 RingWorldDistortion;
            uniform float RingWorldCameraY;
            """ + include("projection") + """
            vec3 ringworldProjectLocal(vec3 local) {
                if (RingWorldLayout.x == 0) return local;
                vec3 eye = vec3(0.0, RingWorldCameraY, RingWorldLayout.x == 2 ? RingWorldVertical.z : 0.0);
                return ring_project_position(local + eye, eye);
            }
            """;

    private LegacyTerrainShaders() { }

    public static String sodium(ResourceLocation id, String source) {
        if (!id.getNamespace().equals("sodium") || source.contains("ringworldProjectLocal")) return source;
        String path = id.getPath();
        if (path.equals("blocks/block_layer_opaque.vsh")) {
            var position = POSITION.matcher(source);
            int main = source.indexOf("void main()");
            if (main < 0 || !position.find(main)) return source;
            return source.substring(0, main) + PROJECTION + "out vec2 ringworldDistance;\n"
                    + source.substring(main, position.end()) + """

                        ringworldDistance = vec2(length(position.xz), length(position));
                        position = ringworldProjectLocal(position);
                    """ + source.substring(position.end());
        }
        if (!path.equals("blocks/block_layer_opaque.fsh") || source.contains("in vec2 ringworldDistance")) return source;
        int main = source.indexOf("void main()");
        int end = source.lastIndexOf('}');
        if (main < 0 || end < main) return source;
        var fog = FOG_OUTPUT.matcher(source).region(main, end);
        if (!fog.find()) return source;
        String unfogged = fog.group(1);
        if (fog.find()) return source;
        return source.substring(0, main) + "in vec2 ringworldDistance;\nuniform ivec4 RingWorldLayout;\n"
                + include("handoff") + source.substring(main, end) + """
                    if (RingWorldLayout.x == 1 && RingWorldLegacyProxyDrawn > 0.5) {
                        float fade = ringLiveCoverageFade(ringworldDistance.y);
                        // Sodium owns pass blending. Dither coverage without changing material state.
                        float threshold = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
                        if (fade > threshold) discard;
                        vec3 proxy = ringProxyTone(%s.rgb, ringworldDistance.x, float(RingWorldLayout.y), u_FogColor.rgb);
                        fragColor.rgb = mix(fragColor.rgb, proxy, ringToneConvergence(fade));
                    }
                """.formatted(unfogged) + source.substring(end);
    }

    public static String iris(String source) {
        if (source == null || source.contains("ringworldProjectLocal")) return source;
        var match = PACK_DECODER.matcher(source);
        if (!match.find()) return source;
        return source.substring(0, match.start()) + "vec3 ringworldProjectLocal(vec3 local);\n"
                + "vec4 getVertexPosition() { vec4 local = " + match.group(1)
                + "; return vec4(ringworldProjectLocal(local.xyz), local.w); }"
                + source.substring(match.end()) + "\n" + PROJECTION;
    }

    private static String include(String name) {
        String path = "/assets/minecraft/shaders/include/ringworld_" + name + ".glsl";
        try (var in = LegacyTerrainShaders.class.getResourceAsStream(path)) {
            if (in == null) throw new IllegalStateException("Missing " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8) + "\n";
        } catch (IOException e) { throw new IllegalStateException("Cannot read " + path, e); }
    }
}

#version 150

#moj_import <fog.glsl>
#moj_import <ringworld_handoff.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler2;
uniform sampler2D RingWorldSurface;
uniform float RingWorldWaterReady;
uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;
uniform ivec4 RingWorldLayout;

in float vertexDistance;
in vec4 vertexColor;
in vec2 texCoord0;
in float ringIntrinsicDistance;
in float ringHandoffDistance;
in vec2 ringWaterUv;
out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    float coverageFade = 0.0;
    if (RingWorldLayout.x != 0 && ringIntrinsicDistance >= 0.0) {
        coverageFade = ringLiveCoverageFade(ringHandoffDistance);
        if (RingWorldLegacyProxyDrawn > 0.5 && (ringWaterSprite(texCoord0, RingWorldWaterStill)
                || ringWaterSprite(texCoord0, RingWorldWaterFlow))) {
            // The Atlas reaches surface depth at handoff.z. Finish matching
            // colour before that point, while both surfaces are still visible.
            float ramp = max(0.0, 2.0 * RingWorldHandoff.z - RingWorldHandoff.x);
            float matchWater = ringSmootherstep(ramp, mix(ramp, RingWorldHandoff.z, 0.90), ringHandoffDistance);
            if (RingWorldWaterReady > 0.5) {
                float grazing = smoothstep(0.70, 0.97, ringIntrinsicDistance / max(0.001, ringHandoffDistance));
                matchWater = mix(matchWater, matchWater * matchWater * matchWater, grazing);
            }
            float matchedAlpha = mix(color.a, 1.0, matchWater);
            vec3 atlasWater = vertexColor.rgb * 0.58;
            float peak = max(atlasWater.r, max(atlasWater.g, atlasWater.b));
            atlasWater = mix(atlasWater, vec3(peak), 0.06) * 0.89;
            if (RingWorldWaterReady > 0.5 && matchWater > 0.0) {
                // Use the same lightmap position as the displayed 1.21.1 Atlas.
                vec3 skyLight = texture(Sampler2, vec2(0.5, 15.0) / 16.0).rgb;
                vec3 captured = textureLod(RingWorldSurface, ringWaterUv, 0.0).rgb * skyLight;
                vec3 delta = abs(captured - atlasWater) / max(skyLight, vec3(0.05));
                atlasWater = mix(atlasWater, captured, smoothstep(0.0, 0.065, max(delta.r, max(delta.g, delta.b))));
            }
            color.rgb = mix(color.rgb, atlasWater, matchWater / max(matchedAlpha, 0.00001));
            color.a = matchedAlpha;
        }
    }
    vec4 fogged = linear_fog(color, vertexDistance, FogStart, FogEnd, FogColor);
    if (coverageFade > 0.0) {
        vec3 proxyTone = ringProxyTone(color.rgb, ringIntrinsicDistance,
            float(RingWorldLayout.y), FogColor.rgb);
        fogged.rgb = mix(fogged.rgb, proxyTone,
            ringToneConvergence(coverageFade));
        fogged.a *= 1.0 - coverageFade;
        if (fogged.a <= 0.001) discard;
    }
    fragColor = fogged;
}

#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <ringworld:render_uniforms.glsl>
#include <ringworld:projection.glsl>
#include <ringworld:surface_layers.glsl>
#include <ringworld:handoff.glsl>

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 2) in float intrinsicDistance;
layout(location = 8) in float surfaceFogDistance;
layout(location = 3) in float intrinsicHeight;
layout(location = 4) in float intrinsicWidth;
layout(location = 7) in vec2 chartOffset;
layout(location = 5) flat in vec3 depthMapping;

layout(location = 0) out vec4 fragColor;

float smootherstep(float edge0, float edge1, float value) {
    float t = clamp((value - edge0) / max(0.0001, edge1 - edge0), 0.0, 1.0);
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

// Clamp each mip to its own wall strip, including the one-row final mip.
// Repeat U in the sampler: fract(U) before derivatives creates a seam LOD spike.
vec4 wallMip(vec2 uv, float strip, float level) {
    float halfTexel = 0.5 / float(textureSize(Sampler3, int(level)).y);
    uv.y = clamp(uv.y, strip * 0.25 + halfTexel, (strip + 1.0) * 0.25 - halfTexel);
    return textureLod(Sampler3, uv, level);
}

vec4 filteredWall(vec2 uv, float strip, vec2 dx, vec2 dy) {
    vec2 size = vec2(textureSize(Sampler3, 0));
    vec2 sx = dx * size;
    vec2 sy = dy * size;
    float footprint2 = max(dot(sx, sx), dot(sy, sy));
    // Keep block centres crisp under magnification. Widen the blend to
    // the full texel before switching to the unmodified mip coordinates.
    if (footprint2 <= 1.0) {
        vec2 span = max(abs(dx) + abs(dy), vec2(sqrt(footprint2)) / size);
        return wallMip(ring_surface_filter(uv, size, span), strip, 0.0);
    }
    float level = min(0.5 * log2(footprint2), log2(size.y * 0.25));
    float low = floor(level);
    float high = ceil(level);
    return mix(wallMip(uv, strip, low), wallMip(uv, strip, high), fract(level));
}

void main() {
    // Tall faces can span eye height. Taking abs at the vertices makes both
    // ends distant and incorrectly draws the Atlas through nearby air.
    float worldY = RingWorldVertical.w - intrinsicHeight;
    float handoffDistance = ring_handoff_distance(intrinsicDistance, worldY - TextureMat[3].y);
    vec2 surfaceUv = texCoord0;
    bool water = surfaceUv.x < 0.0;
    if (water) surfaceUv.x = -1.0 - surfaceUv.x;
    // Only the extra canopy/deck faces end at the band. The terrain
    // triangles remain continuous underneath, including at the X wrap.
    bool replacement = surfaceUv.x > 7.5;
    float capAlpha = replacement ? ring_layer_weight(handoffDistance) : 1.0;
    if (replacement) surfaceUv.x -= 8.0;
    bool side = surfaceUv.x >= 2.0;
    if (side) surfaceUv.x -= 2.0;
    // Compute both sets of derivatives before coverage discard. A helper
    // pixel outside a triangle may see the wall marker at a rim edge.
    // Keep its coordinates independent from the adjacent terrain samples.
    vec2 dx = dFdx(surfaceUv);
    vec2 dy = dFdy(surfaceUv);

    bool rimBridge = texCoord0.y < 0.0 || texCoord0.y > 1.0;
    vec2 wallUv = surfaceUv;
    float strip = 0.0;
    if (rimBridge) {
        float bottomY = RingWorldVertical.y - float(RingWorldLayout.w);
        float vertical = clamp((worldY - bottomY) / max(1.0, float(RingWorldLayout.w)), 0.0, 0.999999);
        // Inner V markers are -1 / 2; outer/top marker is shared.
        strip = intrinsicWidth < 0.0 ? 0.0 : 1.0;
        if (texCoord0.y < -1.5 || texCoord0.y > 2.5) strip += 2.0;
        wallUv = vec2(texCoord0.x, (strip + vertical) / 4.0);
    }
    vec2 wallDx = dFdx(wallUv);
    vec2 wallDy = dFdy(wallUv);

    // Camera-relative X is continuous through the seam on the near arc.
    vec3 surfacePoint = vec3(chartOffset.x, worldY, intrinsicWidth);
    vec3 pointDx = dFdx(surfacePoint);
    vec3 pointDy = dFdy(surfacePoint);

    // Real chunks are the local surface within horizontal AND vertical range.
    // Cross-fade the visual proxy
    // beneath the outer live-chunk band, but do not make it fully opaque until
    // beyond the nominal loaded range. This turns a missing/streaming edge
    // into a soft continuation and keeps nearby rim walls free of proxy
    // geometry.
    float proxyAlpha = smootherstep(
        RingWorldHandoff.z,
        RingWorldHandoff.w,
        handoffDistance
    );
    // Opaque backing only where native geometry leaves the bed uncovered.
    // Nearer live coral and sand still win the depth test.
    float waterY = worldY;
    bool waterBacking = water && proxyAlpha < 1.0
            && TextureMat[3].y > waterY;
    // Interpolate signed offsets before taking their length on the camera side.
    // On the opposite arc the signed X offset crosses its wrap discontinuity.
    float localDistance = intrinsicDistance < 0.25 * float(RingWorldLayout.y)
            ? length(chartOffset) : intrinsicDistance;
    float coverageAlpha = ring_handoff_arrival_alpha(proxyAlpha, localDistance,
            waterBacking ? 1.0 : RingWorldRender.z);
    // A grazing ray through nearby water can miss the live bed entirely.
    // Once settled, fill even the inner arrival gap on all-water faces.
    if (waterBacking && RingWorldRender.z <= 0.001) coverageAlpha = 1.0;
    coverageAlpha *= capAlpha;
    if (coverageAlpha <= 0.001) {
        discard;
    }

    // Walls and hidden pixels need no terrain or crossfade samples.
    vec4 sampled;
    if (rimBridge) {
        vec4 wall = filteredWall(wallUv, strip, wallDx, wallDy);
        // Fine surface variation follows the blocks, including the top
        // of the rim. Retire it before the quarter-block scale aliases.
        bool crest = texCoord0.y > 2.5;
        float period = float(RingWorldLayout.y);
        vec2 face = vec2(wallUv.x * period, crest ? surfacePoint.z : surfacePoint.y);
        vec3 span = abs(pointDx) + abs(pointDy);
        float width = (abs(wallDx.x) + abs(wallDy.x)) * period;
        float visible = 1.0 - smoothstep(0.06, 0.20, max(width, crest ? span.z : span.y));
        wall.rgb *= 1.0 + 0.38 * visible * ring_block_tone(face * 4.0);
        // Decay is a closed height field; never punch holes in wall faces.
        // Only a wall face owns the generated lamps. The crest shares its UV strip.
        sampled = vec4(wall.rgb, crest ? 0.0 : 1.0 - wall.a);
    } else {
        // Keep live water's coordinates. The two sides of a crossfade
        // can have different resolutions but share a mip footprint.
        vec2 footprint = abs(dx) + abs(dy);
        vec2 currentUv = water ? surfaceUv
                : ring_surface_filter(surfaceUv, vec2(textureSize(Sampler0, 0)), footprint);
        sampled = textureGrad(Sampler0, currentUv, dx, dy);
        if (ColorModulator.z < 1.0) {
            vec2 previousUv = water ? surfaceUv
                    : ring_surface_filter(surfaceUv, vec2(textureSize(Sampler1, 0)), footprint);
            vec4 previous = textureGrad(Sampler1, previousUv, dx, dy);
            sampled = mix(previous, sampled, max(ColorModulator.z, 0.0));
        }
        if (replacement) {
            // Reuse the filtered surface for relief on exposed roofs. Bound the
            // brightness change so shores cannot paint a tree blue or a deck
            // sandy. A deck stores the floor in this texture and owns its RGB.
            const vec3 luma = vec3(0.2126, 0.7152, 0.0722);
            // The texture already contains the crown's ambient shading.
            // Compare against a similarly shaded top so the split roof
            // keeps local relief without receiving the same shadow twice.
            float relief = (0.04 + dot(sampled.rgb, luma)) / (0.04 + 0.68 * dot(vertexColor.rgb, luma));
            float shade = mix(1.0, clamp(relief * 0.92, 0.58, 1.00), max(0.0, vertexColor.a));
            shade *= 1.0 - 0.28 * max(0.0, -vertexColor.a);
            sampled = vec4(vertexColor.rgb * shade, 0.0);
        } else if (side) sampled.rgb = vertexColor.rgb * 0.85;
        else sampled.rgb = sampled.rgb * (1.0 - vertexColor.a) + vertexColor.rgb;
    }

    if (!water && !rimBridge && (!replacement || vertexColor.a > 0.0)
            && handoffDistance < ring_surface_shade_limit()) {
        // A crown wall interpolates from +1 at its top to -1 below.
        // Taper the relief to zero through the middle instead of cutting
        // the block pattern and the vertical slope shade at half height.
        float strength = replacement ? min(1.0, vertexColor.a) : 1.0;
        float tone = ring_surface_shade(surfacePoint, pointDx, pointDy, handoffDistance, replacement);
        sampled.rgb *= mix(1.0, tone, strength);
    }

    // A nearly transparent proxy must not occlude fully visible live terrain.
    // Reconstruct depth before the vertex clamp, including triangles that
    // straddle its boundary. Join the native curve to an ordered infinite
    // tail exactly where clamping starts: no plateau and no distance jump.
    bool overlay = TextureMat[0].w > 0.5 && !water && !replacement
            && proxyAlpha > 0.001 && handoffDistance < 2.0 * RingWorldHandoff.y;
    float inverseW = gl_FragCoord.w;
    if (overlay) inverseW = ring_handoff_overlay_inverse_w(inverseW, handoffDistance);
    float nativeDepth = depthMapping.x + depthMapping.y * inverseW;
    float tailOffset = depthMapping.z * inverseW;
    // Both backend NDC ranges map to [0,1] here; reversed depth has far=0.
#ifdef RINGWORLD_REVERSED_DEPTH
    float surfaceDepth = max(nativeDepth, tailOffset);
    gl_FragDepth = mix(0.0, surfaceDepth, proxyAlpha);
#else
    float surfaceDepth = min(nativeDepth, 1.0 + tailOffset);
    gl_FragDepth = mix(1.0, surfaceDepth, proxyAlpha);
#endif

    if (overlay) gl_FragDepth = surfaceDepth;

    if (waterBacking) {
        // Place the backing just before the live fade starts, preserving the
        // physical water silhouette. Use the same ordered far tail on both APIs.
        float inverseW = gl_FragCoord.w * min(1.0, handoffDistance / (0.98 * RingWorldHandoff.x));
        float backNative = depthMapping.x + depthMapping.y * inverseW;
#ifdef RINGWORLD_REVERSED_DEPTH
        float backDepth = max(backNative, depthMapping.z * inverseW);
#else
        float backDepth = min(backNative, 1.0 + depthMapping.z * inverseW);
#endif
        gl_FragDepth = mix(backDepth, surfaceDepth, proxyAlpha);
    }

    // Match the final live chunks' atmosphere before their geometry fades.
    // ColorModulator.y carries the celestial rain fade (1 - rain).
    // Add bounded rain haze beyond the live-terrain transition. Full rain
    // retains 65% of the normal reveal instead of erasing the terrain.
    float rain = 1.0 - clamp(ColorModulator.y, 0.0, 1.0);
    float reveal = ring_handoff_reveal(intrinsicDistance, rain);

    // Atlas samples are exposed top surfaces, so use the same lightmap texel
    // as a real face with maximum sky light and no block light. This carries
    // Minecraft's current RGB sky tint and all client lightmap effects into
    // the visual LOD without pretending that the static atlas contains lamps.
    const vec2 fullSkyNoBlockLight = vec2(0.5 / 16.0, 15.5 / 16.0);
    vec3 surfaceLight = texture(Sampler2, fullSkyNoBlockLight).rgb;
    vec3 litTerrain = sampled.rgb * surfaceLight;
    if (waterBacking) litTerrain *= ring_handoff_water_backing(handoffDistance);
    // Surface texture alpha is a separate server-authored exposed block-light
    // level. Reveal it only when the live lightmap says environmental daylight
    // is low; daytime terrain RGB and nearby real lighting remain untouched.
    float skyBrightness = max(surfaceLight.r, max(surfaceLight.g, surfaceLight.b));
    float nightVisibility = 1.0 - smootherstep(0.38, 0.78, skyBrightness);
    // Do not turn every interpolated neighbour into a broad glowing patch.
    // Keep only the bright core of the authored light sample, then compress
    // it again so distant torches read as restrained pinpricks.
    float authoredLight = clamp(sampled.a, 0.0, 1.0);
    bool gammaLightProfile = RingWorldAtlasLight.x > 0.5;
    float lightCore = gammaLightProfile
        ? authoredLight
        : smootherstep(0.24, 0.84, authoredLight);
    float lightFalloff = gammaLightProfile ? RingWorldAtlasLight.y : 1.35;
    float artificialLight = pow(lightCore, lightFalloff) * nightVisibility;
    vec3 lampColor = vec3(1.00, 0.63, 0.28);
    float lightPeak = gammaLightProfile
        ? RingWorldAtlasLight.z
        : (0.42 + 0.24 * nightVisibility);
    if (rimBridge) {
        // Preserve the filtered area of a cool sea lantern, including subpixel lights.
        // Never feed this signal to the warm terrain-light threshold or use it for opacity.
        litTerrain += sampled.rgb * (vec3(1.0) - surfaceLight) * authoredLight * nightVisibility;
    } else {
        litTerrain += lampColor * artificialLight * lightPeak;
    }
    float contrast = TextureMat[1].w * smoothstep(0.35, 0.85, surfaceLight.g) * (1.0 - rain);
    reveal = mix(reveal, 1.0, 0.72 * contrast) * (1.0 - clamp(ColorModulator.w, 0.0, 1.0));
    float materialY = dot(litTerrain, vec3(0.2126, 0.7152, 0.0722));
    litTerrain *= 1.0 - 0.20 * (1.0 - smoothstep(0.05, 0.80, materialY)) * contrast * (1.0 - nightVisibility);
    // The incomplete texture is deliberately opaque: real generated colours
    // flavour nearby unknown cells, then each published revision cross-fades
    // into the next instead of exposing a hard tile update.
    vec3 terrain = mix(ring_handoff_edge_color(FogColor.rgb), litTerrain, reveal);
    float fog = ring_handoff_environment(handoffDistance, surfaceFogDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd);
    fragColor = vec4(mix(terrain, FogColor.rgb, fog * FogColor.a), coverageAlpha);
}

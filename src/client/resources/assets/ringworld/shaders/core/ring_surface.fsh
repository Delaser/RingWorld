#version 150

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform vec4 ColorModulator;
uniform vec4 FogColor;
uniform ivec4 RingWorldLayout;
uniform vec4 RingWorldVertical;
uniform vec4 RingWorldHandoff;
uniform vec4 RingWorldDetail;
uniform vec4 RingWorldAtmosphere;
uniform vec2 RingWorldLegacyStreaming;
uniform vec4 RingWorldAtlasLight;
in vec2 chartOffset;
in vec3 surfaceView;
uniform vec2 RingWorldPreviewRim;
uniform float RingWorldLayerBand;
uniform float RingWorldAtlasContrast;
uniform vec4 RingWorldCamera;
uniform sampler2D Sampler3;

in vec2 texCoord0;
in vec4 vertexColor;
in float intrinsicDistance;
in float intrinsicHeight;
in float intrinsicWidth;
flat in vec3 depthMapping;

out vec4 fragColor;

float smootherstep(float edge0, float edge1, float value) {
    float t = clamp((value - edge0) / max(0.0001, edge1 - edge0), 0.0, 1.0);
    return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
}

// Clamp each mip to its own wall strip, including the one-row final mip.
// Repeat U in the sampler: fract(U) before derivatives creates a seam spike.
// The band is session-local. Both edges move with the camera without a remesh.
float ring_layer_weight(float distanceToEye) {
    float start = RingWorldHandoff.z;
    // Keep distinct crowns beyond the immediate forest at short view
    // distances. Match RingLayerBand.MIN_SPAN and drawRangeBlocks.
    float span = max(288.0, RingWorldHandoff.y * 1.4 - start);
    float end = start + span * RingWorldLayerBand;
    // Keep the near reveal in the live overlap. Let the far collapse
    // span a quarter of the band so it does not become a thin stripe
    // at long view distances. The floor and its cap share this weight.
    float outerRamp = 0.25 * (end - start);
    float innerRamp = min(24.0, outerRamp);
    return smoothstep(start, start + innerRamp, distanceToEye)
            * (1.0 - smoothstep(end - outerRamp, end, distanceToEye));
}

// Keep a magnified block's centre stable and blend within a screen pixel
// of its edges. When a texel is subpixel the offset is exactly zero.
// Use the original gradients for mip selection across these narrow edges.
vec2 ring_surface_filter(vec2 uv, vec2 dimensions, vec2 footprint) {
    vec2 span = clamp(footprint * dimensions, vec2(0.06), vec2(1.0));
    vec2 local = fract(uv * dimensions) - 0.5;
    vec2 centre = 0.5 - 0.5 * span;
    vec2 filtered = (local - clamp(local, -centre, centre)) / span;
    return uv + (filtered - local) * 0.62 / dimensions;
}

// Keep small changes in tone tied to the block grid. Disable each scale
// before its features become subpixel during motion.
float ring_block_tone(vec2 coord) {
    uvec2 cell = uvec2(ivec2(floor(coord)));
    uint h = cell.x * 1597334677u + cell.y * 3812015801u;
    h = (h ^ (h >> 16u)) * 2246822519u;
    return float(h >> 24u) * (1.0 / 255.0) - 0.5;
}

// Stop before the longitude chart changes sign on the opposite arc.
// Even on a minimum ring the entire fade is safely beyond 192 blocks.
float ring_surface_shade_limit() {
    return min(1280.0, 0.45 * float(RingWorldLayout.y));
}

// Preserve the two directions with the most area. This gives steep cliffs
// vertical detail even when all three vertices use a constant texel.
float ring_surface_shade(vec3 surfacePoint, vec3 pointDx, vec3 pointDy, float distanceToEye, bool crown) {
    float limit = ring_surface_shade_limit();
    float nearSurface = 1.0 - smoothstep(128.0, min(480.0, limit), distanceToEye);
    float middle = 1.0 - smoothstep(192.0, limit, distanceToEye);
    vec3 n = abs(cross(pointDx, pointDy));
    vec3 weights = (n * n) / max(dot(n, n), 1e-14);
    float slope = dot(weights, vec3(0.20, 0.0, 0.12));
    // Restore the canonical block coordinate after measuring the footprint.
    // The camera angle stays bounded even on a long trip around the ring.
    float period = float(RingWorldLayout.y);
    surfacePoint.x = mod(surfacePoint.x + RingWorldCamera.x, period);
    vec2 face = surfacePoint.xz;
    vec3 footprint3 = abs(pointDx) + abs(pointDy);
    vec2 size = footprint3.xz;
    if (n.x > max(n.y, n.z)) {
        face = surfacePoint.zy;
        size = footprint3.zy;
    } else if (n.z > n.y) {
        face = surfacePoint.xy;
        size = footprint3.xy;
    }
    float span = max(size.x, size.y);
    // A single, softer block-scale variation keeps a stable material
    // surface when moving. Do not scatter sub-block noise over the canopy.
    float visible = 1.0 - smoothstep(0.20, 0.72, span);
    // Isolate conditionals from arithmetic for GLSL source rewriters.
    float toneScale = crown ? 0.20 : 0.12;
    float tone = visible * toneScale * ring_block_tone(face);
    float coarse = (1.0 - smoothstep(0.45, 1.44, span)) * ring_block_tone(face * 0.5);
    return 1.0 + nearSurface * tone + middle * (0.18 * coarse - slope);
}

// Clamp each mip to its own wall strip, including the one-row final mip.
// Repeat U in the sampler: fract(U) before derivatives creates a seam spike.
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
    // A tall face can cross eye height. Interpolate the signed height before
    // taking the distance, so the middle of the face yields to nearby terrain.
    float worldY = RingWorldVertical.w - intrinsicHeight;
    float handoffDistance = length(vec2(intrinsicDistance, worldY - RingWorldCamera.y));
    vec2 surfaceUv = texCoord0;
    bool water = surfaceUv.x < 0.0;
    if (water) surfaceUv.x = -1.0 - surfaceUv.x;
    // Only the extra canopy/deck faces end at the band. The terrain
    // triangles remain continuous underneath, including at the X wrap.
    // A deck has an independent floor and no representative colour
    // in the base texture. Keep it through the outer vegetation fade.
    bool structure = surfaceUv.x > 11.5;
    if (structure) surfaceUv.x -= 4.0;
    bool replacement = surfaceUv.x >= 7.5;
    float capAlpha = replacement ? ring_layer_weight(max(intrinsicDistance, abs(RingWorldVertical.w - intrinsicHeight - RingWorldCamera.y))) : 1.0;
    if (structure) {
        capAlpha = smoothstep(RingWorldHandoff.z, RingWorldHandoff.z + 24.0,
                max(intrinsicDistance, abs(RingWorldVertical.w - intrinsicHeight - RingWorldCamera.y)));
    }
    if (replacement) surfaceUv.x -= 8.0;
    bool side = surfaceUv.x >= 1.5;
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
    vec3 surfacePoint = vec3(chartOffset.x, RingWorldVertical.w - intrinsicHeight, intrinsicWidth);
    vec3 pointDx = dFdx(surfacePoint);
    vec3 pointDy = dFdy(surfacePoint);

    float circumference = float(RingWorldLayout.y);
    // The legacy pre-terrain compositor must supply an opaque two-layer
    // underlay before live terrain starts fading. Keep Handoff.w's shared
    // proxy-end meaning intact and localize this 1.21.1 adapter here.
    float sharedLiveFadeStart = RingWorldHandoff.x;
    float legacyProxyFadeStart = max(
        0.0,
        RingWorldHandoff.z - (sharedLiveFadeStart - RingWorldHandoff.z)
    );
    float proxyAlpha = smootherstep(
        legacyProxyFadeStart, RingWorldHandoff.z, handoffDistance
    );
    // During initial chunk/section streaming, keep an opaque Atlas underlay
    // beneath every positive distance. A proven complete finite-band window
    // publishes a step at V, where Experiment 19 is already opaque, so this
    // max becomes an exact visual no-op.
    float streamingProxyAlpha = smootherstep(
        RingWorldLegacyStreaming.x,
        RingWorldLegacyStreaming.y,
        handoffDistance
    );
    // A streaming fallback fills holes in colour only. Keep its depth behind native terrain.
    float fillAlpha = max(proxyAlpha, streamingProxyAlpha);
    bool waterBacking = water && proxyAlpha < 1.0
            && RingWorldCamera.y > RingWorldVertical.w - intrinsicHeight;
    // A positive streaming start means the live window is drawable.
    // Only the mesh's fully wet footprints may back clear water here.
    bool settledWater = waterBacking && RingWorldLegacyStreaming.x > 0.0;
    float coverageAlpha = settledWater ? 1.0 : fillAlpha;
    coverageAlpha *= capAlpha;
    if (coverageAlpha <= 0.001) discard;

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
        wall.rgb *= 1.0 + 0.16 * visible * ring_block_tone(face * 4.0);
        // Decay is a closed height field; never punch holes in wall faces.
        sampled = vec4(wall.rgb, 0.0);
        // The crest shares the UV strip but never owns face lights.
        if (!crest) sampled.a = 1.0 - wall.a;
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
            float shade = mix(1.0, clamp(relief * 0.95, 0.72, 1.00), max(0.0, vertexColor.a));
            float undersideShade = structure ? 0.28 : 0.18;
            shade *= 1.0 - undersideShade * max(0.0, -vertexColor.a);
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

    float streamingDistance = 1.05 * RingWorldHandoff.y;
    float nativeDepth = depthMapping.x + depthMapping.y * gl_FragCoord.w;
    float surfaceDepth = min(nativeDepth, 1.0 + depthMapping.z * gl_FragCoord.w);
    gl_FragDepth = mix(1.0, surfaceDepth, proxyAlpha);
    if (waterBacking || fillAlpha > proxyAlpha) {
        // Stop the water underlay just before live terrain fades, leaving
        // nearby beds visible. Streaming still backs the entire live range.
        float backingDistance = settledWater ? 0.98 * RingWorldHandoff.x : streamingDistance;
        float inverseW = gl_FragCoord.w * min(1.0, handoffDistance / backingDistance);
        float backDepth = min(depthMapping.x + depthMapping.y * inverseW, 1.0 + depthMapping.z * inverseW);
        gl_FragDepth = mix(backDepth, surfaceDepth, proxyAlpha);
    }
    // Give native wall faces depth priority while their colour fades over the Atlas rim.
    if (rimBridge && handoffDistance < RingWorldHandoff.y) {
        float nativeWeight = 1.0 - smoothstep(RingWorldHandoff.z, RingWorldHandoff.y, handoffDistance);
        float behindW = gl_FragCoord.w / (1.0 + 1.5 * nativeWeight * gl_FragCoord.w);
        float rimDepth = min(depthMapping.x + depthMapping.y * behindW, 1.0 + depthMapping.z * behindW);
        gl_FragDepth = max(gl_FragDepth, rimDepth);
    }
    // A flat streaming preview is pushed behind live terrain. A submerged
    // rim must not win against that same floor. Keep the rim as a colour
    // fallback if there is no floor fragment, including along the outer face.
    if (rimBridge && RingWorldPreviewRim.y > 0.0
            && RingWorldCamera.y - RingWorldPreviewRim.x < RingWorldHandoff.z
            && surfacePoint.y < RingWorldPreviewRim.x - 0.0078125) {
        // The flat floor's projected distance is at most its intrinsic
        // distance times the radius ratio. Convert this bound to W on
        // this ray, with a small margin for depth precision at long views.
        float behind = streamingDistance * RingWorldPreviewRim.y * 1.01 + 1.5;
        float inverseW = gl_FragCoord.w * length(surfaceView) / behind;
        float backingDepth = min(depthMapping.x + depthMapping.y * inverseW,
                1.0 + depthMapping.z * inverseW);
        gl_FragDepth = max(gl_FragDepth, backingDepth);
    }
    float terrainDetail = smootherstep(
        RingWorldDetail.x, RingWorldDetail.y, intrinsicDistance);
    float rain = 1.0 - clamp(ColorModulator.y, 0.0, 1.0);
    float reveal = mix(RingWorldDetail.z, RingWorldDetail.w, terrainDetail);
    float handoffEnvelope = 1.0 - smootherstep(
        RingWorldHandoff.z, RingWorldDetail.y, intrinsicDistance
    );
    float handoffRevealFloor = mix(
        RingWorldDetail.w, 1.0, handoffEnvelope
    );
    reveal = max(reveal, handoffRevealFloor);
    float farFraction = clamp(intrinsicDistance / (circumference * 0.5), 0.0, 1.0);
    float distanceHaze = mix(
        RingWorldAtmosphere.x,
        RingWorldAtmosphere.y,
        pow(farFraction, RingWorldAtmosphere.z)
    );
    // Match the live shader. Rain acts on distant tone only, never on coverage or depth.
    reveal *= (1.0 - distanceHaze * terrainDetail) * (1.0 - 0.35 * rain * terrainDetail);

    // Match 1.21.1 light.glsl and the lightmap's linear sampler exactly.
    // UV2=(0,240) is clamped after division by 256, leaving Y=15/16 halfway
    // between lightmap rows 14 and 15 rather than sampling row 15's centre.
    const vec2 fullSkyNoBlockLight = vec2(0.5 / 16.0, 15.0 / 16.0);
    vec3 surfaceLight = texture(Sampler2, fullSkyNoBlockLight).rgb;
    vec3 litTerrain = sampled.rgb * surfaceLight;
    if (waterBacking) {
        // An elevated water plane can win depth before the ramp ends.
        // Restore its daylight while native translucency still covers it.
        float restoreStart = mix(legacyProxyFadeStart, RingWorldHandoff.z, 0.35);
        float restoreEnd = mix(legacyProxyFadeStart, RingWorldHandoff.z, 0.70);
        litTerrain *= mix(0.30, 1.0, smoothstep(restoreStart, restoreEnd, handoffDistance));
    }
    // Texture alpha is independent server-authored exposed block light, not
    // terrain opacity. Reveal its warm contribution only as daylight falls.
    float skyBrightness = max(surfaceLight.r, max(surfaceLight.g, surfaceLight.b));
    float nightVisibility = 1.0 - smootherstep(0.38, 0.78, skyBrightness);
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
        // Cool lamps keep their filtered area independently of the closed wall coverage.
        litTerrain += sampled.rgb * (vec3(1.0) - surfaceLight) * authoredLight * nightVisibility;
    } else {
        litTerrain += lampColor * artificialLight * lightPeak;
    }
    float contrast = RingWorldAtlasContrast * smoothstep(0.35, 0.85, surfaceLight.g) * clamp(ColorModulator.y, 0.0, 1.0);
    reveal = mix(reveal, 1.0, 0.72 * contrast) * (1.0 - clamp(ColorModulator.w, 0.0, 1.0));
    float materialY = dot(litTerrain, vec3(0.2126, 0.7152, 0.0722));
    litTerrain *= 1.0 - 0.20 * (1.0 - smoothstep(0.05, 0.80, materialY)) * contrast * (1.0 - nightVisibility);
    // Dark profiles use exact backdrop RGB at the proxy boundary instead of
    // the atmosphere-coloured vanilla fog that would leave a pale outline.
    // Atmosphere retains the live FogColor supplied every frame.
    vec3 edgeColor = FogColor.rgb;
    if (ColorModulator.x > 1.5) {
        edgeColor = vec3(1.0 / 255.0, 1.0 / 255.0, 3.0 / 255.0);
    } else if (ColorModulator.x > 0.5) {
        edgeColor = vec3(5.0 / 255.0, 8.0 / 255.0, 16.0 / 255.0);
    }
    fragColor = vec4(mix(edgeColor, litTerrain, reveal), coverageAlpha);
}

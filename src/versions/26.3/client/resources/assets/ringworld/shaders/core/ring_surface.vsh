#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <ringworld:render_uniforms.glsl>
#include <ringworld:surface_layers.glsl>
#include <ringworld:projection.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec4 Color;

layout(location = 0) out vec2 texCoord0;
layout(location = 1) out vec4 vertexColor;
layout(location = 2) out float intrinsicDistance;
layout(location = 6) out float handoffDistance;
layout(location = 8) out float surfaceFogDistance;
layout(location = 3) out float intrinsicHeight;
layout(location = 4) out float intrinsicWidth;
layout(location = 7) out vec2 chartOffset;
layout(location = 5) flat out vec3 depthMapping;

const float TAU = 6.28318530717958647692;
// The complete-ring surface is visual sky LOD, not ordinary world geometry.
// Keep its physical X/Y perspective, but prevent Minecraft's chunk-derived
// far plane from clipping large rings. A 16,384-block circumference has an
// approximately 4,950-block diameter while the normal 28-chunk level far
// plane is only about 1,792 blocks. Clamping clip-space Z leaves X/Y/W (and
// therefore apparent curvature) untouched. Vertices behind the eye retain
// normal frustum clipping. The 26.2 adapter supplies the reversed far boundary
// in ModelOffset.z, using the active backend's [-1,1] or [0,1] depth range.
const float FAR_BACKGROUND_DEPTH = 0.9999;

void main() {
    // Texture UVs can be constant across an entire steep face. Recover
    // geometry from Position instead, so shared vertices stay shared.
    float vertexAngle = atan(Position.x, -Position.y);
    float originalRadius = length(Position.xy);
    // Position.xy is the global cylinder and ModelOffset.x is the canonical
    // camera angle. Wrapping the angle gives the shortest distance even
    // at U=0/1, so the handoff cannot acquire a second seam.
    float deltaAngle = mod(vertexAngle - ModelOffset.x + TAU * 0.5, TAU) - TAU * 0.5;
    chartOffset = vec2(deltaAngle * float(RingWorldLayout.y) / TAU, Position.z - ModelOffset.y);
    // A diameter crossing changes the longitude chart by half a turn. Fade
    // to chart-independent distant detail before the source chunks retire.
    intrinsicDistance = mix(length(chartOffset), 0.5 * float(RingWorldLayout.y), RingWorldWaterChart.w);
    // RingLayerBand.groundV packs a signed floor outside the wall markers.
    // Move the shared vertex, never cut two differently projected sheets.
    vec3 projected = Position;
    texCoord0 = UV0;
    vertexColor = vec4(Color.rgb, 0.0);
    if (UV0.x > 7.5) {
        // RingLayerBand.capV carries unwrapped U across X zero. Recover
        // the width coordinate before the fragment tests for a wall strip.
        bool underside = UV0.y > 1.5;
        // The first crown is centred over X = 0 and begins at a
        // small negative U. Only a value in the deck range is a deck.
        bool deck = UV0.y < -0.5;
        float u = UV0.y + (underside ? -2.0 : deck ? 2.0 : 0.0);
        float v = (Position.z - RingWorldRender.x) / float(RingWorldLayout.z);
        texCoord0 = vec2(8.0 + u, clamp(v, 0.0, 1.0));
        vertexColor.a = underside ? -1.0 : deck ? 0.0 : 1.0;
    } else if (abs(UV0.y) >= 4.0) {
        float offset = 2.0 * floor(UV0.y * 0.5);
        texCoord0.y -= offset;
        float floorY = offset * 0.5 - sign(offset) * 2.0;
        float distanceToEye = ring_handoff_distance(intrinsicDistance,
                RingWorldVertical.w - originalRadius - TextureMat[3].y);
        float weight = ring_layer_weight(distanceToEye);
        float radius = mix(originalRadius, RingWorldVertical.w - floorY, weight);
        projected.xy *= radius / max(originalRadius, 0.0001);
        originalRadius = radius;
        vertexColor.a = weight;
    }
    // Premultiply only floor colours. Steep sides and roofs own their RGB.
    float materialU = UV0.x < 0.0 ? -1.0 - UV0.x : UV0.x;
    if (materialU < 2.0) vertexColor.rgb *= vertexColor.a;
    if (RingWorldDistortion.x > 0.5) {
        vec3 point = vec3(vertexAngle * float(RingWorldLayout.y) / TAU,
                float(RingWorldLayout.y) / TAU + RingWorldVertical.x - originalRadius, Position.z);
        projected = ring_trial_position(point, TextureMat[3].xyz);
    }
    gl_Position = ProjMat * ModelViewMat * vec4(projected, 1.0);
    // Unclipped perspective depth is offset + scale / clipW. Derive the
    // compression join from the actual clip boundary to avoid any band of
    // equal depths before the correction starts.
    // Projection uniforms are vertex-only in 26.3.
    float ndcOffset = ProjMat[2][2] / ProjMat[2][3];
    float ndcScale = ProjMat[3][2] - ndcOffset * ProjMat[3][3];
#ifdef RINGWORLD_REVERSED_DEPTH
    float windowScale = ModelOffset.z < 0.0 ? 0.5 : 1.0;
    float windowOffset = ModelOffset.z < 0.0 ? 0.5 : 0.0;
    float boundaryDepth = ModelOffset.z * windowScale + windowOffset;
    const float farDepth = 0.0;
#else
    const float windowScale = 0.5;
    const float windowOffset = 0.5;
    const float boundaryDepth = FAR_BACKGROUND_DEPTH * 0.5 + 0.5;
    const float farDepth = 1.0;
#endif
    vec2 nativeDepth = vec2(ndcOffset * windowScale + windowOffset,
                           ndcScale * windowScale);
    float boundaryW = nativeDepth.y / (boundaryDepth - nativeDepth.x);
    depthMapping = vec3(nativeDepth, (boundaryDepth - farDepth) * boundaryW);
    if (gl_Position.w > 0.0) {
#ifdef RINGWORLD_REVERSED_DEPTH
        gl_Position.z = max(gl_Position.z, gl_Position.w * ModelOffset.z);
#else
        gl_Position.z = min(
            gl_Position.z,
            gl_Position.w * FAR_BACKGROUND_DEPTH
        );
#endif
    }

    intrinsicHeight = originalRadius;
    // Native section traversal has a vertical range as well as an X/Z range.
    // Keep horizontal distance for materials; use canonical height for coverage.
    float cameraY = TextureMat[3].y;
    float worldY = RingWorldVertical.w - intrinsicHeight;
    handoffDistance = ring_handoff_distance(intrinsicDistance, worldY - cameraY);
    // Match the live terrain's spherical environmental fog at the join.
    // The chunk coverage metric above deliberately remains cylindrical.
    float straight = length(vec2(intrinsicDistance, worldY - cameraY));
    float curved = length((ModelViewMat * vec4(projected, 1.0)).xyz);
    surfaceFogDistance = max(straight, curved);
    intrinsicWidth = Position.z;
}

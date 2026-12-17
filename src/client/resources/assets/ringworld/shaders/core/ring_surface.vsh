#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform ivec4 RingWorldLayout;
uniform vec4 RingWorldVertical;
uniform vec4 RingWorldCamera;
uniform vec4 RingWorldHandoff;
uniform float RingWorldLayerBand;
out vec2 chartOffset;
out float surfaceFogDistance;
uniform vec4 RingWorldDistortion;

#moj_import <ringworld_projection.glsl>

out vec2 texCoord0;
out vec4 vertexColor;
out float intrinsicDistance;
out float handoffDistance;
out float intrinsicHeight;
out float intrinsicWidth;
flat out vec3 depthMapping;

const float TAU = 6.28318530717958647692;
#moj_import <ringworld_depth.glsl>

float layerWeight(float d) {
    float start = RingWorldHandoff.z;
    float end = start + max(288.0, RingWorldHandoff.y * 1.4 - start) * RingWorldLayerBand;
    float outerRamp = 0.25 * (end - start);
    float innerRamp = min(24.0, outerRamp);
    return smoothstep(start, start + innerRamp, d) * (1.0 - smoothstep(end - outerRamp, end, d));
}

void main() {
    vec3 point = Position;
    // Correct only the interpolated endpoint. The encoded layer floor
    // already has its true height and must never receive this drop again.
    point.y -= round((1.0 - Color.a) * 255.0);
    texCoord0 = UV0;
    float circumference = float(RingWorldLayout.y);
    float deltaX = mod(Position.x - RingWorldCamera.x + circumference * 0.5, circumference)
            - circumference * 0.5;
    // Keep Atlas detail independent of the longitude switch at the axis.
    intrinsicDistance = mix(length(vec2(deltaX, Position.z - RingWorldCamera.z)),
            circumference * 0.5, RingWorldCamera.w);
    // One continuous base lattice. Resolve the floor before projection so
    // adjacent triangles share their edge throughout both transition ramps.
    chartOffset = vec2(deltaX, Position.z - RingWorldCamera.z);
    vertexColor = vec4(Color.rgb, 0.0);
    if (UV0.x > 7.5) {
        bool underside = UV0.y > 1.5;
        bool deck = UV0.y < -0.5;
        // Keep cap decoding explicit across shader preprocessors. Nested
        // conditional expressions can be reassociated into a bool/float cast.
        float u = UV0.y;
        vertexColor.a = 1.0;
        if (underside) {
            u -= 2.0;
            vertexColor.a = -1.0;
        } else if (deck) {
            u += 2.0;
            vertexColor.a = 0.0;
        }
        float v = Position.z / float(RingWorldLayout.z) + 0.5;
        texCoord0 = vec2((UV0.x > 11.5 ? 12.0 : 8.0) + u, clamp(v, 0.0, 1.0));
    } else if (abs(UV0.y) >= 4.0) {
        float offset = 2.0 * floor(UV0.y * 0.5);
        texCoord0.y -= offset;
        float floorY = offset * 0.5 - sign(offset) * 2.0;
        float weight = layerWeight(max(intrinsicDistance, abs(Position.y - RingWorldCamera.y)));
        point.y = mix(point.y, floorY, weight);
        vertexColor.a = weight;
    }
    vec3 projected = ring_project_position(point, RingWorldCamera.xyz);
    gl_Position = ProjMat * ModelViewMat * vec4(projected, 1.0);
    depthMapping = ring_depth_mapping(ProjMat);
    if (gl_Position.w > 0.0) {
        gl_Position.z = min(gl_Position.z, gl_Position.w * FAR_BACKGROUND_DEPTH);
    }

    intrinsicHeight = circumference / TAU + RingWorldVertical.x - point.y;
    handoffDistance = length(vec2(intrinsicDistance, point.y - RingWorldCamera.y));
    intrinsicWidth = Position.z;
    // Retain the native handoff distance used by the live terrain shaders.
    // The environmental fog and layer fade have their own distance metrics.
    surfaceFogDistance = max(handoffDistance, length((ModelViewMat * vec4(projected, 1.0)).xyz));
    float materialU = UV0.x < 0.0 ? -1.0 - UV0.x : UV0.x;
    if (materialU < 2.0) vertexColor.rgb *= vertexColor.a;
}

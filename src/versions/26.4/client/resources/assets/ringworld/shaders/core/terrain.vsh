#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:globals.glsl>
#include <ringworld:render_uniforms.glsl>
#include <ringworld:projection.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>
#include <minecraft:terrainglobals.glsl>
#ifndef MULTIDRAW_TERRAIN
    #include <minecraft:chunksection.glsl>
#endif

#ifdef MULTIDRAW_TERRAIN
layout(location = 0) in ivec3 ChunkPosition;
layout(location = 1) in float ChunkVisibility;
layout(location = 2) in ivec2 BufferStartOffsets;
#endif

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler2;
#endif

uniform usamplerBuffer TerrainVertexBuffer;

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexColor;
layout(location = 3) out vec2 texCoord0;
layout(location = 4) out float chunkVisibility;

vec3 unpackPosition(int packed) {
    return vec3((packed & 0xFF) - 7, ((packed >> 8) & 0xFF) - 7, ((packed >> 16) & 0xFF) - 7) / 15.0f;
}

// unpackUnorm4x8 intrinsic requires OpenGL 4.0+, this "should" be lowered down to same gpu instructions as unpackUnorm4x8
vec4 unpackUnorm(uint packed) {
    return vec4((packed & 0xFFu), ((packed >> 8u) & 0xFFu), ((packed >> 16u) & 0xFFu), ((packed >> 24u) & 0xFFu)) / 255.0f;
}

struct VertexData {
    vec3 position;
    vec4 color;
    vec2 UV0;
    vec2 UV2;
};

VertexData decodeVertex(usamplerBuffer vertexBuffer, ivec2 vertexBufferOffsets, int vertexID) {
    int faceID = vertexID >> 2; // gl_VertexIndex / 4
    int cornerID = vertexID & 3; // gl_VertexIndex % 4

    int startOffset = vertexBufferOffsets.x + faceID * PER_FACE_INCREMENT;

    uvec4 packedData1 = texelFetch(vertexBuffer, startOffset);
    uvec4 packedData2 = texelFetch(vertexBuffer, startOffset + 1);

    int posPacked = int(packedData1.x);
    uint colorPacked = packedData1.y;
    int bakedQuadIndex = int(packedData2.y);

    uint brightnessPacked = packedData1.z;
    uint brightnessShiftVal = 8u * uint(cornerID);
    uint brightnessUint = (brightnessPacked >> brightnessShiftVal) & 0xFFu;
    float brightness = brightnessUint / 255.0;

    int lightCoordIndex = startOffset + 3 + (cornerID >> 1);
    uint lightCoord01 = packedData1.w;
    uint lightCoord23 = packedData2.r;
    uint lightCoordUint = ((cornerID >> 1) == 1) ? lightCoord23 : lightCoord01;

    uint shiftVal = 16u * (uint(cornerID) & 1u);
    lightCoordUint = (lightCoordUint >> shiftVal) & 0xFFFFu;
    vec2 UV2 = unpackUnorm(lightCoordUint).xy;

    int bakedQuadBufferIndex = vertexBufferOffsets.y + (bakedQuadIndex * PER_BAKED_FACE_INCREMENT) + cornerID * PER_BAKED_FACE_VERTEX_INCREMENT;
    vec4 bakedPackedData1 = uintBitsToFloat(texelFetch(vertexBuffer, bakedQuadBufferIndex));
    float uv0V = uintBitsToFloat(texelFetch(vertexBuffer, bakedQuadBufferIndex + 1).r);

    vec3 position = unpackPosition(posPacked) + vec3(bakedPackedData1.x, bakedPackedData1.y, bakedPackedData1.z);
    vec4 color = vec4(unpackUnorm(colorPacked).yzw * brightness, 1.0f) ;
    vec2 UV0 = vec2(bakedPackedData1.w, uv0V);

    return VertexData(position, color, UV0, UV2);
}

layout(location = 5) out float ringIntrinsicDistance;
layout(location = 6) out float ringHandoffDistance;
layout(location = 8) out vec2 ringWaterDistances;

layout(location = 7) out vec2 ringWaterUv;

float ring_circumference() {
    return float(RingWorldLayout.y);
}

bool ring_active() {
    return RingWorldLayout.x != 0;
}

// Keep the last live chunks gently atmospheric without raising an obvious
// fog-colour wall at their outer edge. The distant ring now supplies the
// remainder of the handoff through a broad alpha cross-fade.
const float RING_FOG_DISTANCE_SCALE = 1.02;

void main() {
    VertexData vertex = decodeVertex(TerrainVertexBuffer, BufferStartOffsets, gl_VertexIndex);
    vec3 vanillaPos = vertex.position + (ChunkPosition - CameraBlockPos) + CameraOffset;
    chunkVisibility = mix(1.0, ChunkVisibility, clamp((length(vanillaPos) - 16.0) / 16.0, 0.0, 1.0));
    ringWaterUv = vec2(0.0);
    if (!ring_active() || RingWorldLayout.x == 2) {
        vec3 local = vanillaPos;
        if (RingWorldLayout.x == 2) {
            // Local principal curvatures of the torus. Keep the block grid
            // level within reach and retain vanilla Nether fog and cave depth.
            float major = float(RingWorldLayout.y) / 6.28318530718;
            float minor = float(RingWorldLayout.z) / 6.28318530718;
            float c = cos((float(CameraBlockPos.z % RingWorldLayout.z) - CameraOffset.z) / minor);
            vec2 d = max(abs(local.xz) - 6.0, vec2(0.0));
            vec2 k = vec2(c / max(major + minor * c, 96.0), 1.0 / minor);
            vec2 lift = k * d * d / (sqrt(1.0 + k * k * d * d) + 1.0);
            local.y += lift.x + lift.y;
        }
        gl_Position = ProjMat * ModelViewMat * vec4(local, 1.0);
        sphericalVertexDistance = fog_spherical_distance(vanillaPos);
        cylindricalVertexDistance = fog_cylindrical_distance(vanillaPos);
        #ifdef OIT_ALPHA_ONLY
    vertexColor = vertex.color;
#else
    vertexColor = vertex.color * sample_lightmap(Sampler2, vertex.UV2);
#endif
        texCoord0 = vertex.UV0;
        ringIntrinsicDistance = -1.0;
        ringHandoffDistance = -1.0;
        ringWaterDistances = vec2(-1.0);
        return;
    }

    vec3 vertexCanonical = vertex.position + vec3(ChunkPosition);
    ringWaterUv = vec2((float(ChunkPosition.x % RingWorldLayout.y) + vertex.position.x) / float(RingWorldLayout.y),
            (vertexCanonical.z - RingWorldRender.x) / float(RingWorldLayout.z));
    // Vanilla's CameraOffset is the translation from the integer camera
    // origin to the real camera (normally the negated fractional position).
    // Therefore camera world-space is block origin minus this offset. Using
    // plus here doubles sub-block movement and snaps every block boundary.
    vec3 cameraCanonical = vec3(CameraBlockPos) - CameraOffset;
    vec3 pos = ring_project_position(vertexCanonical, cameraCanonical);
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);

    // Chunk loading is measured along the intrinsic surface coordinates, not
    // by the shorter chord through the rendered cylinder. Preserve the curved
    // position for geometry while using the greater of both distances for
    // fog, so the final loaded chunks fully dissolve before their hard edge.
    sphericalVertexDistance = RING_FOG_DISTANCE_SCALE * max(
        fog_spherical_distance(pos),
        fog_spherical_distance(vanillaPos)
    );
    cylindricalVertexDistance = RING_FOG_DISTANCE_SCALE * max(
        fog_cylindrical_distance(pos),
        fog_cylindrical_distance(vanillaPos)
    );
    #ifdef OIT_ALPHA_ONLY
    vertexColor = vertex.color;
#else
    vertexColor = vertex.color * sample_lightmap(Sampler2, vertex.UV2);
#endif
    texCoord0 = vertex.UV0;
    // Horizontal intrinsic distance matches chunk loading and the textured
    // surface shader. The fragment shader uses it to reveal the already-drawn
    // distant ring beneath only the final live terrain band.
    ringIntrinsicDistance = length(vanillaPos.xz);
    // Match the proxy's intrinsic horizontal + canonical vertical coverage.
    ringHandoffDistance = ring_handoff_distance(ringIntrinsicDistance, vanillaPos.y);
    ringWaterDistances = ring_water_distances(vanillaPos, cameraCanonical.y);
}

#version 150

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform sampler2D Sampler2;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;
uniform int FogShape;
uniform ivec4 RingWorldLayout;
uniform vec4 RingWorldVertical;
uniform vec4 RingWorldCamera;
uniform vec4 RingWorldDistortion;

#moj_import <ringworld_projection.glsl>

out float vertexDistance;
out vec4 vertexColor;
out vec2 texCoord0;
out float ringIntrinsicDistance;
out float ringHandoffDistance;
out vec2 ringWaterUv;

const float TAU = 6.28318530717958647692;
const float RING_FOG_DISTANCE_SCALE = 1.02;

void main() {
    vec3 vanillaPos = Position + ChunkOffset;
    vec3 pos = vanillaPos;
    ringIntrinsicDistance = -1.0;
    ringHandoffDistance = -1.0;
    ringWaterUv = vec2(0.0);
    if (RingWorldLayout.x == 2) {
        pos = ring_project_position(RingWorldCamera.xyz + vanillaPos, RingWorldCamera.xyz);
    } else if (RingWorldLayout.x != 0) {
        vec3 cameraCanonical = RingWorldCamera.xyz;
        vec3 vertexCanonical = cameraCanonical + vanillaPos;
        ringWaterUv = vec2(vertexCanonical.x / float(RingWorldLayout.y),
                          (vertexCanonical.z + float(RingWorldLayout.z / 2)) / float(RingWorldLayout.z));
        pos = ring_project_position(vertexCanonical, cameraCanonical);
        ringIntrinsicDistance = length(vanillaPos.xz);
        ringHandoffDistance = length(vanillaPos);
    }

    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    vertexDistance = RingWorldLayout.x != 1
        ? fog_distance(ModelViewMat, vanillaPos, FogShape)
        : RING_FOG_DISTANCE_SCALE * max(
            fog_distance(ModelViewMat, pos, FogShape), fog_distance(ModelViewMat, vanillaPos, FogShape));
    vertexColor = Color * minecraft_sample_lightmap(Sampler2, UV2);
    texCoord0 = UV0;
}

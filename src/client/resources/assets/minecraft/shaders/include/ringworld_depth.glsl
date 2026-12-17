// OpenGL perspective depth used by both the Atlas and the cloud deck.
// Window depth is min(A + B / w, 1 + C / w). The two lines meet at
// NDC 0.9999. Keep the same float arithmetic for coincident surfaces.
const float FAR_BACKGROUND_DEPTH = 0.9999;

vec3 ring_depth_mapping(mat4 projection) {
    // Join perspective depth to an ordered far tail at the clipping boundary.
    float ndcOffset = projection[2][2] / projection[2][3];
    float ndcScale = projection[3][2] - ndcOffset * projection[3][3];

    const float windowScale = 0.5;
    const float windowOffset = 0.5;
    const float boundaryDepth = FAR_BACKGROUND_DEPTH * 0.5 + 0.5;
    const float farDepth = 1.0;

    vec2 nativeDepth = vec2(ndcOffset * windowScale + windowOffset,
                           ndcScale * windowScale);
    float boundaryW = nativeDepth.y / (boundaryDepth - nativeDepth.x);
    return vec3(nativeDepth, (boundaryDepth - farDepth) * boundaryW);
}

float ring_cloud_clip_z(vec4 clip, mat4 projection) {
    if (clip.w <= 0.0 || projection[2][3] == 0.0
            || clip.z <= FAR_BACKGROUND_DEPTH * clip.w) return clip.z;
    vec3 mapping = ring_depth_mapping(projection);
    if (mapping.y >= 0.0 || mapping.z >= 0.0) return clip.z;
    // Convert the shared 1 + C / w tail back to clip space.
    return clip.w + 2.0 * mapping.z;
}

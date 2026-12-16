// Native horizontal traversal and vertical section limits are independent.
// All terrain adapters and the Atlas use this same coverage metric.
float ring_handoff_distance(float horizontal, float vertical) {
    return max(horizontal, abs(vertical));
}

// A ray entering water nearby can reach its floor beyond live coverage.
// Use the world's bottom as a conservative bound; no sampled seabed is needed.
// This only advances the water opacity ramp, never terrain coverage itself.
vec2 ring_water_distances(vec3 relative, float cameraY) {
    float horizontal = length(relative.xz);
    float ordinary = ring_handoff_distance(horizontal, relative.y);
    float surfaceDrop = -relative.y;
    float surfaceDistance = length(relative);
    if (surfaceDrop <= 0.0) return vec2(surfaceDistance, ordinary);
    float bottomY = RingWorldVertical.y - float(RingWorldLayout.w);
    float floorDrop = max(surfaceDrop, cameraY - bottomY);
    // The bottom is only a bound. Near a shallow pool, a nearly horizontal ray
    // would otherwise turn even the first few blocks of water completely opaque.
    // Keep the inner fifth of the native fade range available for local detail.
    float rayScale = min(5.0, floorDrop / max(surfaceDrop, 0.25));
    return vec2(surfaceDistance, max(ordinary, horizontal * rayScale));
}

// Mirrors RingNearbyProjection: unit arc spacing nearby, positive spacing everywhere.
float ring_trial_angle(float delta, float vertexY) {
    float circumference = float(RingWorldLayout.y);
    float u = mod(delta + circumference * 0.5, circumference) - circumference * 0.5;
    float a = abs(u), core = RingWorldDistortion.y, end = RingWorldDistortion.z;
    float nearSlope = 1.0 / max(RingWorldDistortion.w + RingWorldVertical.x - vertexY,
            core * 2.0);
    float midpoint = (core + end) * 0.5;
    float farSlope = (3.141592653589793 - nearSlope * midpoint) / (circumference * 0.5 - midpoint);
    float length = end - core;
    float value;
    if (a <= core) value = nearSlope * a;
    else if (a < end) {
        float t = (a - core) / length;
        value = nearSlope * a + (farSlope - nearSlope) * length * (t*t*t - 0.5*t*t*t*t);
    } else value = nearSlope * midpoint + farSlope * (length * 0.5 + a - end);
    return sign(u) * value;
}
vec3 ring_trial_position(vec3 point, vec3 camera) {
    float angle = ring_trial_angle(point.x - camera.x, point.y);
    float radius = RingWorldDistortion.w + RingWorldVertical.x - point.y;
    float cameraRadius = RingWorldDistortion.w + RingWorldVertical.x - camera.y;
    return vec3(radius * sin(angle), cameraRadius - radius * cos(angle), point.z - camera.z);
}

// Canonical world coordinates to camera-local circumference, up and width.
vec3 ring_project_position(vec3 vertexCanonical, vec3 cameraCanonical) {
    if (RingWorldDistortion.x > 0.5) return ring_trial_position(vertexCanonical, cameraCanonical);
    float circumference = float(RingWorldLayout.y);
    float baseRadius = circumference / (2.0 * 3.14159265358979323846);
    float deltaAngle = 6.28318530717958647692
        * (vertexCanonical.x - cameraCanonical.x) / circumference;
    float vertexRadius = baseRadius + RingWorldVertical.x - vertexCanonical.y;
    float cameraRadius = baseRadius + RingWorldVertical.x - cameraCanonical.y;
    return vec3(
        vertexRadius * sin(deltaAngle),
        cameraRadius - vertexRadius * cos(deltaAngle),
        vertexCanonical.z - cameraCanonical.z
    );
}

// The Atlas keeps distant fragments ordered beyond the normal clip range.
// Clouds use vanilla pipelines, so derive the depth convention from the
// perspective matrix. In clip space the Atlas's 1/w tail is a straight line.
// Preserve native depth up to the join, and leave the projected shape alone.
float ring_cloud_clip_z(vec4 clip, mat4 projection) {
    if (clip.w <= 0.0 || projection[2][3] == 0.0) return clip.z;
    float offset = projection[2][2] / projection[2][3];
    float scale = projection[3][2] - offset * projection[3][3];
    bool reversed = scale > 0.0;
    float farZ = reversed ? (offset < -0.5 ? -1.0 : 0.0) : 1.0;
    float boundary = farZ + (reversed ? 0.0001 : -0.0001);
    float joinW = scale / (boundary - offset);
    if (joinW <= 0.0 || clip.w <= joinW) return clip.z;
    return farZ * clip.w + (boundary - farZ) * joinW;
}

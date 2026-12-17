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
// Principal curvatures of the Nether torus, with a six-block level interaction zone.
vec2 ring_torus_curvature(float cameraZ) {
    float major = float(RingWorldLayout.y) / 6.28318530718;
    float minor = float(RingWorldLayout.z) / 6.28318530718;
    float c = cos(mod(cameraZ, float(RingWorldLayout.z)) / minor);
    return vec2(c / max(major + minor * c, 96.0), 1.0 / minor);
}

vec3 ring_project_position(vec3 vertexCanonical, vec3 cameraCanonical) {
    if (RingWorldLayout.x == 2) {
        vec3 local = vertexCanonical - cameraCanonical;
        vec2 d = max(abs(local.xz) - 6.0, vec2(0.0));
        vec2 k = ring_torus_curvature(cameraCanonical.z);
        vec2 lift = k * d * d / (sqrt(1.0 + k * k * d * d) + 1.0);
        local.y += lift.x + lift.y;
        return local;
    }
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

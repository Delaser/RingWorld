// The band is session-local. Both edges move with the camera without a remesh.
float ring_layer_weight(float distanceToEye) {
    float start = RingWorldHandoff.z;
    // At low view distances, keep enough room for both ramps and a
    // resolved crown between them. Match RingLayerBand.drawRangeBlocks.
    float span = max(96.0, RingWorldHandoff.y * 1.4 - start);
    float end = start + span * ColorModulator.x;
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
    return uv + (filtered - local) * 0.9 / dimensions;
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
    surfacePoint.x = mod(surfacePoint.x + ModelOffset.x * (period / 6.28318530718), period);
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
    vec2 visible = 1.0 - smoothstep(vec2(0.20), vec2(0.72), vec2(1.0, 3.0) * span);
    float tone = visible.x * (crown ? 0.5 : 0.27) * ring_block_tone(face)
               + visible.y * (crown ? 0.6 : 0.36) * ring_block_tone(face * 3.0);
    // Restore some texture on steep faces where UVs select a single
    // colour. Retire this two-block scale before it becomes subpixel.
    float coarse = (1.0 - smoothstep(0.45, 1.44, span)) * ring_block_tone(face * 0.5);
    return 1.0 + nearSurface * tone + middle * (0.40 * coarse - slope);
}

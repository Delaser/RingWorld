// The band is session-local. Both edges move with the camera without a remesh.
float ring_layer_weight(float distanceToEye) {
    float start = RingWorldHandoff.z;
    float end = mix(start, RingWorldHandoff.y * 1.4, ColorModulator.x);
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

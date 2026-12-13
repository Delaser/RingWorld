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

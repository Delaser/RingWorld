// The band is session-local. Both edges move with the camera without a remesh.
float ring_layer_weight(float distanceToEye) {
    float start = RingWorldHandoff.z;
    float end = mix(start, RingWorldHandoff.y * 1.4, ColorModulator.x);
    float ramp = min(24.0, 0.25 * (end - start));
    return smoothstep(start, start + ramp, distanceToEye)
            * (1.0 - smoothstep(end - ramp, end, distanceToEye));
}

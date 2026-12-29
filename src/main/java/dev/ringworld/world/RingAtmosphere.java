package dev.ringworld.world;

/** Local sky exposure. Never changes the world's light level, weather or fog distances. */
public final class RingAtmosphere {
    private RingAtmosphere() { }

    public static float exposure(RingGeometry ring, int wallTop, int wallThickness,
                                 double eyeY, double eyeZ, double forwardZ) {
        if (ring == null || ring.toroidal() || !Double.isFinite(eyeY)
                || !Double.isFinite(eyeZ) || !Double.isFinite(forwardZ)) return 0;
        // Approach space before the axis handoff even on a minimum-size ring.
        double radius = ring.radius();
        double start = Math.min(0.64 * radius, Math.max(144, Math.min(224, 0.12 * radius)));
        double end = Math.min(0.94 * radius, start + Math.max(96, Math.min(384, 0.24 * radius)));
        double altitude = smooth(start, end, eyeY - ring.surfaceReferenceY());
        if (altitude == 1 || wallThickness <= 0) return (float) altitude;

        // Both width edges are measured from block boundaries, not block centres.
        double edge = Math.abs(eyeZ) - ring.widthBlocks() * 0.5;
        double rim = smooth(-wallThickness - 12, -wallThickness, edge)
                * smooth(wallTop - 5, wallTop + 1, eyeY);
        double outward = smooth(0.05, 0.92, eyeZ < 0 ? -forwardZ : forwardZ);
        double exterior = smooth(0, 24, edge);
        double side = exterior + (1 - exterior) * rim * outward;
        return (float) (altitude + (1 - altitude) * side);
    }

    private static double smooth(double from, double to, double value) {
        double t = Math.max(0.0, Math.min(1.0, (value - from) / (to - from)));
        return t * t * (3 - 2 * t);
    }
}

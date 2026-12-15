package dev.ringworld.world;

/** Vertical speed envelope for rigid bodies. Units are blocks and seconds. */
public final class RingFlightCeiling {
    private RingFlightCeiling() {}

    // Stay outside the player transition zone, even when the craft has passengers.
    public static double top(RingGeometry ring) {
        return ring.physicalCenterY() - 24.0;
    }

    /** Return a change to linear Y velocity only. Never pull a stationary body down. */
    public static double correction(RingGeometry ring, double highestY, double vy, double seconds) {
        if (ring.toroidal() || !Double.isFinite(highestY) || !Double.isFinite(vy)
                || !Double.isFinite(seconds) || seconds <= 0.0 || vy <= 0.0) return 0.0;
        double room = Math.max(0.0, top(ring) - highestY);
        // Taper over half a second and never spend more than the remaining clearance.
        return Math.min(0.0, room / Math.max(0.5, seconds) - vy);
    }
}

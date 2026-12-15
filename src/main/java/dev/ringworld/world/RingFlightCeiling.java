package dev.ringworld.world;

/** Vertical speed envelope for rigid bodies. Units are blocks and seconds. */
public final class RingFlightCeiling {
    private RingFlightCeiling() {}

    // Stay outside the player transition zone, even when the craft has passengers.
    public static double top(RingGeometry ring) {
        return ring.physicalCenterY() - 24.0;
    }

    /**
     * Forces that run after the speed check can still carry a body past the limit.
     * During an ascent the high corner can also rise a little from rotation.
     * Allow that final eighth of a block while in contact. For an assembly
     * already well above the limit, only cancel new upward translation.
     */
    public static double overshoot(RingGeometry ring, double highestY, double rise) {
        if (ring.toroidal() || !Double.isFinite(highestY) || !Double.isFinite(rise)
                || rise <= 0.0) return 0.0;
        double excess = Math.max(0.0, highestY - top(ring));
        return excess <= rise + 0.125 ? excess : rise;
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

package dev.ringworld.world;

/** Horizontal relationship math for level and track geometry with a positive circumference. */
public final class RingPeriodicCoordinates {
    private RingPeriodicCoordinates() { }

    public static double nearestX(double value, double reference, int circumference) {
        // Most pairs are already canonical and nearby. Keep exact half-lap ties,
        // signed zero and noncanonical inputs on the original rounding path.
        double wrapped;
        if (value > 0.0 && value < circumference) {
            double delta = reference - value;
            if (Math.abs(delta) < circumference * 0.5) return value;
            // The common seam crossing needs one lap. Leave exact ties and
            // values near the next rounding boundary to Math.rint below.
            if (Math.abs(delta) > circumference * 0.5 && Math.abs(delta) < circumference * 1.25) {
                return delta < 0.0 ? value - circumference : value + circumference;
            }
            wrapped = value;
        } else {
            wrapped = value % circumference;
            if (wrapped < 0.0) wrapped += circumference;
        }
        return wrapped + Math.rint((reference - wrapped) / circumference) * circumference;
    }
}

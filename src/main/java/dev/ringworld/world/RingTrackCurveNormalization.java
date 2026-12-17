package dev.ringworld.world;

import java.util.Objects;

/** Whole-curve periodic normalization; control points are never wrapped independently. */
public final class RingTrackCurveNormalization {
    private RingTrackCurveNormalization() {}

    public record Point(double x, double y, double z) {
        public Point {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
                throw new IllegalArgumentException("curve point must be finite");
        }
        public Point shiftX(double offset) { return new Point(x + offset, y, z); }
    }

    public record Curve(
            Point startFirst,
            Point startSecond,
            Point blockEntityFirst,
            Point blockEntitySecond,
            Point axisFirst,
            Point axisSecond,
            Point normalFirst,
            Point normalSecond,
            Double smoothingFirst,
            Double smoothingSecond,
            boolean primary,
            boolean girder,
            String material) {
        public Curve {
            Objects.requireNonNull(startFirst, "startFirst");
            Objects.requireNonNull(startSecond, "startSecond");
            Objects.requireNonNull(blockEntityFirst, "blockEntityFirst");
            Objects.requireNonNull(blockEntitySecond, "blockEntitySecond");
            Objects.requireNonNull(axisFirst, "axisFirst");
            Objects.requireNonNull(axisSecond, "axisSecond");
            Objects.requireNonNull(normalFirst, "normalFirst");
            Objects.requireNonNull(normalSecond, "normalSecond");
            Objects.requireNonNull(material, "material");
            requireFiniteOptional(smoothingFirst);
            requireFiniteOptional(smoothingSecond);
        }

        public Curve shiftWholeX(double offset) {
            if (!Double.isFinite(offset)) throw new IllegalArgumentException("curve shift must be finite");
            return new Curve(startFirst.shiftX(offset), startSecond.shiftX(offset),
                    blockEntityFirst.shiftX(offset), blockEntitySecond.shiftX(offset),
                    axisFirst, axisSecond, normalFirst, normalSecond,
                    smoothingFirst, smoothingSecond, primary, girder, material);
        }

        public Curve secondary() {
            return new Curve(startSecond, startFirst, blockEntitySecond, blockEntityFirst,
                    axisSecond, axisFirst, normalSecond, normalFirst,
                    smoothingSecond, smoothingFirst, !primary, girder, material);
        }
    }

    public record Normalized(Curve curve, int xWindingLaps, long wholeShiftLaps) {}

    /** Aligns the first start with its canonical owner image and shifts every absolute curve point together. */
    public static Normalized normalize(
            Curve curve, double canonicalFirstX, double canonicalSecondX, double circumferenceBlocks) {
        if (curve == null || !Double.isFinite(canonicalFirstX) || !Double.isFinite(canonicalSecondX)
                || !Double.isFinite(circumferenceBlocks) || circumferenceBlocks <= 0)
            throw new IllegalArgumentException("invalid curve normalization input");
        long shiftLaps = exactLap(canonicalFirstX - curve.startFirst().x(), circumferenceBlocks);
        Curve shifted = curve.shiftWholeX(shiftLaps * circumferenceBlocks);
        if (Math.abs(shifted.startSecond().x() - shifted.startFirst().x()) >= circumferenceBlocks / 2.0)
            throw new IllegalArgumentException("curve endpoints do not form a compact periodic edge");
        requireSameCanonicalImage(shifted.startFirst().x(), canonicalFirstX, circumferenceBlocks);
        requireSameCanonicalImage(shifted.startSecond().x(), canonicalSecondX, circumferenceBlocks);
        long winding = exactLap(shifted.startSecond().x() - canonicalSecondX, circumferenceBlocks);
        if (winding < Integer.MIN_VALUE || winding > Integer.MAX_VALUE)
            throw new IllegalArgumentException("curve winding exceeds integer range");
        return new Normalized(shifted, (int) winding, shiftLaps);
    }

    private static long exactLap(double value, double circumference) {
        double quotient = value / circumference;
        if (!Double.isFinite(quotient) || quotient < Long.MIN_VALUE || quotient > Long.MAX_VALUE)
            throw new IllegalArgumentException("curve lap is out of range");
        long lap = Math.round(quotient);
        double reconstructed = lap * circumference;
        double tolerance = Math.max(1.0, Math.abs(value)) * 1.0e-10;
        if (Math.abs(value - reconstructed) > tolerance)
            throw new IllegalArgumentException("curve point is not a periodic image of its owner");
        return lap;
    }

    private static void requireSameCanonicalImage(double actual, double canonical, double circumference) {
        exactLap(actual - canonical, circumference);
    }

    private static void requireFiniteOptional(Double value) {
        if (value != null && !Double.isFinite(value))
            throw new IllegalArgumentException("curve smoothing must be finite");
    }
}

package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingTrackCompatibilitySchema;
import dev.ringworld.world.RingGeometry;
import net.minecraft.world.phys.Vec3;

/** Periodic relationship math used by Create carriage anchors and bogey wheels. */
public final class RingCreate610CarriageCoordinates {
    private RingCreate610CarriageCoordinates() { }

    public static Vec3 nearestImage(
            Vec3 value, Vec3 reference, RingTrackCompatibilitySchema schema) {
        requireFinite(value, "value");
        requireFinite(reference, "reference");
        double x = RingCreate610TrackRuntime.nearestPeriodicX(value.x, reference.x, schema);
        return x == value.x ? value : new Vec3(x, value.y, value.z);
    }

    public static double distance(
            Vec3 first, Vec3 second, RingTrackCompatibilitySchema schema) {
        return Math.sqrt(distanceSquared(first, second, schema));
    }

    public static double distanceSquared(
            Vec3 first, Vec3 second, RingTrackCompatibilitySchema schema) {
        requireFinite(first, "reference");
        requireFinite(second, "value");
        double dx = RingCreate610TrackRuntime.nearestPeriodicX(second.x, first.x, schema) - first.x;
        double dy = second.y - first.y;
        double dz = second.z - first.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Selects one transient compact image for a coupling without mutating its anchors. */
    public static CouplingAnchors couplingAnchors(
            Vec3 first, Vec3 second, Vec3 camera, RingGeometry geometry) {
        requireFinite(first, "first coupling anchor");
        requireFinite(second, "second coupling anchor");
        requireFinite(camera, "coupling camera");
        if (geometry == null) throw new IllegalStateException("missing Create coupling geometry");
        Vec3 firstImage = image(first, camera.x, geometry);
        Vec3 secondImage = image(second, firstImage.x, geometry);
        return new CouplingAnchors(firstImage, secondImage);
    }

    /** Selects one transient coupling-anchor image nearest the render camera. */
    public static Vec3 couplingAnchorNearCamera(
            Vec3 anchor, Vec3 camera, RingGeometry geometry) {
        requireFinite(anchor, "coupling anchor");
        requireFinite(camera, "coupling camera");
        if (geometry == null) throw new IllegalStateException("missing Create coupling geometry");
        return image(anchor, camera.x, geometry);
    }

    /** Returns a canonical ownership midpoint while keeping the relationship local. */
    public static Vec3 canonicalMidpoint(
            Vec3 first, Vec3 second, RingTrackCompatibilitySchema schema) {
        requireFinite(first, "first");
        Vec3 image = nearestImage(second, first, schema);
        double midpointX = canonicalX((first.x + image.x) * 0.5, schema);
        double midpointY = (first.y + image.y) * 0.5;
        double midpointZ = (first.z + image.z) * 0.5;
        Vec3 midpoint = new Vec3(midpointX, midpointY, midpointZ);
        requireFinite(midpoint, "midpoint");
        return midpoint;
    }

    private static double canonicalX(double value, RingTrackCompatibilitySchema schema) {
        if (!Double.isFinite(value))
            throw new IllegalStateException("non-finite Create carriage midpoint");
        double circumference = schema.circumferenceBlocks();
        double canonical = value - Math.floor(value / circumference) * circumference;
        if (!Double.isFinite(canonical) || canonical < 0.0 || canonical >= circumference)
            throw new IllegalStateException("Create carriage midpoint canonicalization failed");
        return canonical;
    }

    private static Vec3 image(Vec3 value, double referenceX, RingGeometry geometry) {
        double x = geometry.nearestImageX(value.x, referenceX);
        if (!Double.isFinite(x))
            throw new IllegalStateException("non-finite Create coupling image");
        return x == value.x ? value : new Vec3(x, value.y, value.z);
    }

    private static void requireFinite(Vec3 value, String label) {
        if (value == null || !Double.isFinite(value.x)
                || !Double.isFinite(value.y) || !Double.isFinite(value.z)) {
            throw new IllegalStateException("non-finite Create carriage " + label);
        }
    }

    public record CouplingAnchors(Vec3 first, Vec3 second) { }
}

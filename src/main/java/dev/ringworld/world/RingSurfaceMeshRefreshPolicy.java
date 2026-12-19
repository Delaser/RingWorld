package dev.ringworld.world;

/** Pure revision policy for the client Atlas height mesh. */
public final class RingSurfaceMeshRefreshPolicy {
    private RingSurfaceMeshRefreshPolicy() { }
    private static final double STANDARD_WATER_Y = RingGeometry.SURFACE_Y - 1.0 - 1.0 / 9.0;

    /**
     * A partial Atlas has one flat mesh. At the standard Overworld datum,
     * match the open top of a source block in the last flooded row. Using
     * the projection origin instead raises the preview above live water
     * and exposes a second strip of wall at the shore.
     */
    public static double displayReferenceY(boolean complete, int referenceY, int seaLevel) {
        if (complete || referenceY != RingGeometry.SURFACE_Y || seaLevel != referenceY - 1) {
            return referenceY;
        }
        return STANDARD_WATER_Y;
    }

    /** Bounds belong to the displayed mesh, even while a newer Atlas is being built. */
    public static Preview preview(RingGeometry geometry, boolean detailed,
                                  double floorY, int wallThickness) {
        if (detailed || geometry.toroidal() || floorY != STANDARD_WATER_Y) return null;
        return new Preview(floorY, RingCloudBounds.betweenInnerRimFaces(geometry, wallThickness),
                geometry.radius());
    }

    public record Preview(double floorY, RingCloudBounds inner, double radius) {
        public boolean needsBacking(boolean drawable, double eyeY, double eyeZ) {
            return !drawable && eyeY > floorY && eyeY < RingGeometry.SURFACE_Y + radius
                    && eyeZ > inner.minimumZ() && eyeZ < inner.maximumZ();
        }

        /** Bound projected chord length by intrinsic distance, including nearby correction. */
        public float chordScale(double projectionRadius) {
            return (float)((projectionRadius + RingGeometry.SURFACE_Y - floorY) / radius);
        }
    }

    public static boolean shouldRebuild(boolean sameAtlas, boolean hasVertexBuffer,
                                        boolean detailed, boolean bufferedDetailed,
                                        long heightFingerprint, long bufferedHeightFingerprint) {
        return !sameAtlas || !hasVertexBuffer || detailed != bufferedDetailed
                || detailed && heightFingerprint != bufferedHeightFingerprint;
    }
}

package dev.ringworld.world;

/** Pure revision policy for the client Atlas height mesh. */
public final class RingSurfaceMeshRefreshPolicy {
    private RingSurfaceMeshRefreshPolicy() { }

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
        return seaLevel - 1.0 / 9.0;
    }

    public static boolean shouldRebuild(boolean sameAtlas, boolean hasVertexBuffer,
                                        boolean detailed, boolean bufferedDetailed,
                                        long heightFingerprint, long bufferedHeightFingerprint) {
        return !sameAtlas || !hasVertexBuffer || detailed != bufferedDetailed
                || detailed && heightFingerprint != bufferedHeightFingerprint;
    }
}

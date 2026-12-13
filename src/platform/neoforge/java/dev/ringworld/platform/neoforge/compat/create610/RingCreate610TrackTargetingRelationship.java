package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.world.RingBlockCoordinates;
import dev.ringworld.world.RingGeometry;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * One canonical Create track-target selection and its transient compact image.
 * The selected owner chooses the presentation lap; a Bezier target then chooses
 * its nearest image relative to that selected owner. Callers must never project
 * the two fields independently or write an image back to an ItemStack or save.
 */
public record RingCreate610TrackTargetingRelationship(
        BlockPos selectedOwner, @Nullable BlockPos bezierTarget) {

    public RingCreate610TrackTargetingRelationship {
        if (selectedOwner == null)
            throw new IllegalArgumentException("Create track target owner is missing");
    }

    /** Canonicalizes packet ingress before any server graph or ItemStack mutation. */
    public static RingCreate610TrackTargetingRelationship canonicalOwnership(
            BlockPos selected, @Nullable BlockPos bezier, RingGeometry geometry) {
        if (selected == null || geometry == null)
            throw new IllegalArgumentException("Create track target ownership is incomplete");
        BlockPos canonicalSelected = RingBlockCoordinates.canonicalBlockPos(selected, geometry);
        BlockPos canonicalBezier = bezier == null ? null
                : RingBlockCoordinates.canonicalBlockPos(bezier, geometry);
        requireCanonical(canonicalSelected, geometry, "selected owner");
        if (canonicalBezier != null)
            requireCanonical(canonicalBezier, geometry, "Bezier target");
        return new RingCreate610TrackTargetingRelationship(
                canonicalSelected, canonicalBezier);
    }

    /**
     * Projects a canonical relationship into one compact presentation chart.
     * The selected owner is nearest the external reference. The Bezier target
     * is nearest that selected image, preserving the curve key as one local
     * relationship even when the canonical owners straddle the seam.
     */
    public RingCreate610TrackTargetingRelationship presentationImage(
            double referenceChartX, RingGeometry geometry) {
        return presentationImage(referenceChartX, selectedOwner.getZ(), geometry);
    }

    public RingCreate610TrackTargetingRelationship presentationImage(
            double referenceChartX, double referenceChartZ, RingGeometry geometry) {
        if (geometry == null)
            throw new IllegalArgumentException("Create track target geometry is missing");
        requireCanonical(selectedOwner, geometry, "selected owner");
        if (bezierTarget != null)
            requireCanonical(bezierTarget, geometry, "Bezier target");
        BlockPos selectedImage = RingBlockCoordinates.nearestImageBlockPos(
                selectedOwner, referenceChartX, referenceChartZ, geometry);
        BlockPos bezierImage = bezierTarget == null ? null
                : RingBlockCoordinates.nearestImageBlockPos(
                        bezierTarget, selectedImage.getX(), selectedImage.getZ(), geometry);
        if (selectedImage == selectedOwner && bezierImage == bezierTarget) return this;
        return new RingCreate610TrackTargetingRelationship(selectedImage, bezierImage);
    }

    /**
     * Returns the canonical transient key for a server-side Bezier connection
     * lookup. The raw target may be the compact image reconstructed from saved
     * relationship data; neither the relationship nor its owner is mutated.
     */
    public static BlockPos canonicalBezierLookupKey(
            BlockPos owner, BlockPos rawBezierTarget, RingGeometry geometry) {
        RingCreate610TrackTargetingRelationship relationship =
                canonicalOwnership(owner, rawBezierTarget, geometry);
        return relationship.bezierTarget;
    }

    /**
     * Returns the transient Bezier connection key in the owning client's
     * presentation chart. The owning receiver selects the chart for both
     * fields, so the compact relationship cannot split across laps.
     */
    public static BlockPos presentationBezierLookupKey(
            BlockPos presentationOwner, BlockPos rawBezierTarget,
            RingGeometry geometry) {
        RingCreate610TrackTargetingRelationship canonical =
                canonicalOwnership(presentationOwner, rawBezierTarget, geometry);
        return canonical.presentationImage(presentationOwner.getX(), presentationOwner.getZ(), geometry).bezierTarget;
    }

    /** Returns the matching projected receiver without changing native call order. */
    public BlockPos projectedReceiver(BlockPos nativeReceiver,
            double referenceChartX, RingGeometry geometry) {
        return projectedReceiver(nativeReceiver, referenceChartX, nativeReceiver.getZ(), geometry);
    }

    public BlockPos projectedReceiver(BlockPos nativeReceiver,
            double referenceChartX, double referenceChartZ, RingGeometry geometry) {
        RingCreate610TrackTargetingRelationship image =
                presentationImage(referenceChartX, referenceChartZ, geometry);
        if (nativeReceiver.equals(selectedOwner)) return image.selectedOwner;
        if (bezierTarget != null && nativeReceiver.equals(bezierTarget))
            return image.bezierTarget;
        throw new IllegalStateException(
                "Create track targeting receiver is not part of its selected relationship: "
                        + nativeReceiver);
    }

    public static void requireCanonical(
            BlockPos position, RingGeometry geometry, String label) {
        if (position == null || geometry == null)
            throw new IllegalArgumentException("Create track " + label + " is incomplete");
        BlockPos canonical = RingBlockCoordinates.canonicalBlockPos(position, geometry);
        if (!canonical.equals(position))
            throw new IllegalStateException(
                    "Create track " + label + " is not canonical: " + position);
    }
}

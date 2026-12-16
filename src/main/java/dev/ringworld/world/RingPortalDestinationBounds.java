package dev.ringworld.world;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Bounds for portal searches and absolute arrival coordinates. */
public final class RingPortalDestinationBounds {
    /** Vanilla {@code PortalForcer#createPortal} searches this far from its anchor. */
    public static final int CREATION_SEARCH_RADIUS = 16;
    /** Covers the widest vanilla portal frame/foundation offset from a portal block. */
    public static final int FRAME_CLEARANCE = 3;

    private RingPortalDestinationBounds() { }

    /**
     * A portal rectangle may span a seam even when its POI and saved link are
     * canonical. Normalize the resulting absolute arrival before the server
     * consumes it. Only toroidal destinations wrap Z.
     */
    public static Vec3 canonicalArrival(RingGeometry destination, Vec3 position) {
        double x = destination.wrapX(position.x);
        double z = destination.wrapZ(position.z);
        return x == position.x && z == position.z ? position : new Vec3(x, position.y, z);
    }

    /** Lowest Z at which a portal block and its complete frame remain clear of the low rim. */
    public static int safePortalMinZ(RingGeometry geometry) {
        return safePortalMinZ(geometry, RingGenerationBoundary.RIM_THICKNESS);
    }

    public static int safePortalMinZ(RingGeometry geometry, int rimThicknessBlocks) {
        return geometry.minWidthZ() + rimThicknessBlocks + FRAME_CLEARANCE;
    }

    /** Highest Z at which a portal block and its complete frame remain clear of the high rim. */
    public static int safePortalMaxZ(RingGeometry geometry) {
        return safePortalMaxZ(geometry, RingGenerationBoundary.RIM_THICKNESS);
    }

    public static int safePortalMaxZ(RingGeometry geometry, int rimThicknessBlocks) {
        return geometry.maxWidthZ() - rimThicknessBlocks - FRAME_CLEARANCE;
    }

    /** Lowest creation/search anchor whose entire 16-block creation sweep stays safe. */
    public static int safeAnchorMinZ(RingGeometry geometry) {
        return safeAnchorMinZ(geometry, RingGenerationBoundary.RIM_THICKNESS);
    }

    public static int safeAnchorMinZ(RingGeometry geometry, int rimThicknessBlocks) {
        return safePortalMinZ(geometry, rimThicknessBlocks) + CREATION_SEARCH_RADIUS;
    }

    /** Highest creation/search anchor whose entire 16-block creation sweep stays safe. */
    public static int safeAnchorMaxZ(RingGeometry geometry) {
        return safeAnchorMaxZ(geometry, RingGenerationBoundary.RIM_THICKNESS);
    }

    public static int safeAnchorMaxZ(RingGeometry geometry, int rimThicknessBlocks) {
        return safePortalMaxZ(geometry, rimThicknessBlocks) - CREATION_SEARCH_RADIUS;
    }

    /**
     * Normalizes an already dimension-scaled Overworld target. X is periodic;
     * Y is unchanged; finite Z is clamped far enough inward for vanilla's
     * complete portal-creation search envelope.
     */
    public static BlockPos normalizeSearchAnchor(RingGeometry geometry, BlockPos target) {
        return normalizeSearchAnchor(geometry, target, RingGenerationBoundary.RIM_THICKNESS);
    }

    public static BlockPos normalizeSearchAnchor(
            RingGeometry geometry, BlockPos target, int rimThicknessBlocks) {
        int minZ = safeAnchorMinZ(geometry, rimThicknessBlocks);
        int maxZ = safeAnchorMaxZ(geometry, rimThicknessBlocks);
        if (minZ > maxZ) {
            throw new IllegalArgumentException("ring width cannot contain a safe Nether portal search envelope");
        }
        int z = Math.max(minZ, Math.min(maxZ, target.getZ()));
        return new BlockPos(geometry.wrapBlockX(target.getX()), target.getY(), z);
    }

    /** Rank existing portals from the destination, allowing safe portals right up to the rim. */
    public static BlockPos existingPortalAnchor(RingGeometry geometry, BlockPos target, int rimThicknessBlocks) {
        int z = net.minecraft.util.Mth.clamp(target.getZ(), safePortalMinZ(geometry, rimThicknessBlocks),
                safePortalMaxZ(geometry, rimThicknessBlocks));
        return new BlockPos(geometry.wrapBlockX(target.getX()), target.getY(), z);
    }

    /** True when a discovered portal block and its frame remain inside the playable interior. */
    public static boolean isSafePortalBlock(RingGeometry geometry, BlockPos portalBlock) {
        return isSafePortalBlock(geometry, portalBlock, RingGenerationBoundary.RIM_THICKNESS);
    }

    public static boolean isSafePortalBlock(
            RingGeometry geometry, BlockPos portalBlock, int rimThicknessBlocks) {
        return portalBlock.getZ() >= safePortalMinZ(geometry, rimThicknessBlocks)
                && portalBlock.getZ() <= safePortalMaxZ(geometry, rimThicknessBlocks);
    }

    /** Flat POI queries centred on all three local X images expose either side of the seam. */
    public static List<BlockPos> periodicQueryAnchors(RingGeometry geometry, BlockPos normalizedAnchor) {
        int x = geometry.wrapBlockX(normalizedAnchor.getX());
        int circumference = geometry.circumferenceBlocks();
        return List.of(
                new BlockPos(x, normalizedAnchor.getY(), normalizedAnchor.getZ()),
                new BlockPos(x - circumference, normalizedAnchor.getY(), normalizedAnchor.getZ()),
                new BlockPos(x + circumference, normalizedAnchor.getY(), normalizedAnchor.getZ()));
    }

    /** Periodic-X equivalent of vanilla's squared distance used to select a portal POI. */
    public static double periodicDistanceSquared(
            RingGeometry geometry, BlockPos anchor, BlockPos candidate) {
        double dx = geometry.shortestCircumferenceDelta(anchor.getX(), candidate.getX());
        double dy = candidate.getY() - anchor.getY();
        double dz = candidate.getZ() - anchor.getZ();
        return dx * dx + dy * dy + dz * dz;
    }
}

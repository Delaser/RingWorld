package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Keep each structure start and all its pieces in the chart in which they were
 * generated. Translate the destination window, never mutate shared piece boxes.
 */
public final class RingStructureWindow {
    private RingStructureWindow() {}

    /** The disk format stores canonical start keys. Reject aliases, even when they are nearby. */
    public static int referenceDistance(ChunkPos start, ChunkPos target, RingGeometry ring) {
        if (ring == null || !ring.toroidal()) return start.getChessboardDistance(target);
        int width = ring.widthChunks();
        int length = ring.circumferenceChunks();
        if (!canonical(start, length, width) || !canonical(target, length, width)) return Integer.MAX_VALUE;
        int dx = Math.abs(start.x() - target.x());
        int dz = Math.abs(start.z() - target.z());
        return Math.max(Math.min(dx, length - dx), Math.min(dz, width - dz));
    }

    private static boolean canonical(ChunkPos pos, int length, int width) {
        return pos.x() >= 0 && pos.x() < length && pos.z() >= 0 && pos.z() < width;
    }

    /** When both objects are fully canonical, there is only one possible intersection. */
    public static boolean needsImage(BoundingBox piece, int minX, int minZ, int maxX, int maxZ, RingGeometry ring) {
        return piece.minX() < 0 || piece.maxX() >= ring.circumferenceBlocks()
                || piece.minZ() < 0 || piece.maxZ() >= ring.widthBlocks()
                || minX < 0 || maxX >= ring.circumferenceBlocks() || minZ < 0 || maxZ >= ring.widthBlocks();
    }

    public static BlockPos near(BoundingBox piece, int x, int y, int z, RingGeometry geometry) {
        BlockPos center = piece.getCenter();
        return new BlockPos((int) geometry.nearestImageX(x, center.getX()), y,
                (int) geometry.nearestImageZ(z, center.getZ()));
    }

    public static ChunkPos chunk(BoundingBox piece, ChunkPos target, RingGeometry geometry) {
        if (!needsImage(piece, target.getMinBlockX(), target.getMinBlockZ(),
                target.getMaxBlockX(), target.getMaxBlockZ(), geometry)) return target;
        BlockPos pos = near(piece, target.getMinBlockX(), 0, target.getMinBlockZ(), geometry);
        return ChunkPos.containing(pos);
    }

    public static BoundingBox window(BoundingBox piece, BoundingBox target, RingGeometry geometry) {
        if (!needsImage(piece, target.minX(), target.minZ(), target.maxX(), target.maxZ(), geometry)) return target;
        BlockPos pos = near(piece, target.minX(), target.minY(), target.minZ(), geometry);
        return target.moved(pos.getX() - target.minX(), 0, pos.getZ() - target.minZ());
    }
}

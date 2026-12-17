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

    public static BlockPos near(BoundingBox piece, int x, int y, int z, RingGeometry geometry) {
        BlockPos center = piece.getCenter();
        return new BlockPos((int) geometry.nearestImageX(x, center.getX()), y,
                (int) geometry.nearestImageZ(z, center.getZ()));
    }

    public static ChunkPos chunk(BoundingBox piece, ChunkPos target, RingGeometry geometry) {
        BlockPos pos = near(piece, target.getMinBlockX(), 0, target.getMinBlockZ(), geometry);
        return new ChunkPos(pos);
    }

    public static BoundingBox window(BoundingBox piece, BoundingBox target, RingGeometry geometry) {
        BlockPos pos = near(piece, target.minX(), target.minY(), target.minZ(), geometry);
        return target.moved(pos.getX() - target.minX(), 0, pos.getZ() - target.minZ());
    }
}

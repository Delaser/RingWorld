package dev.ringworld.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;

/** Runs only during decoration, touching the supplied chunk and no neighbours. */
public final class RingIndustrialElementPlacement {
    private RingIndustrialElementPlacement() { }
    @FunctionalInterface public interface TerrainHeight { int at(int canonicalX, int z); }

    public static void install(ChunkAccess chunk, RingGeometry geometry, int wallHeight,
                               RingWallStyle style, long seed, TerrainHeight terrain) {
        if (!RingIndustrialElements.enabled(style) || style.thicknessBlocks() < 2 || wallHeight <= 0) return;
        int top = RingGenerationBoundary.wallTopExclusive(chunk.getMinY(), chunk.getHeight(), wallHeight);
        var cp = chunk.getPos();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int thickness = style.thicknessBlocks();
        int maxRelief = RingIndustrialElements.MAX_RELIEF;
        for (int side = 0; side < 2; side++) {
            int inward = side == 0 ? 1 : -1;
            int edge = side == 0 ? geometry.minWidthZ() : geometry.maxWidthZ();
            int face = edge + inward * (thickness - 1);
            int near = (cp.getMinBlockZ() - face) * inward;
            int far = (cp.getMaxBlockZ() - face) * inward;
            int first = Math.max(-Math.min(maxRelief, thickness - 1), Math.min(near, far));
            int last = Math.min(maxRelief, Math.max(near, far));
            if (first > last) continue;
            int[] tops = new int[maxRelief + 1];
            int previousCenter = Integer.MIN_VALUE, base = 0;
            for (int x = cp.getMinBlockX(); x <= cp.getMaxBlockX(); x++) {
                var feature = RingIndustrialElements.feature(x, geometry.circumferenceBlocks(), seed, side);
                if (!RingIndustrialElements.intersects(feature, first, last)) continue;
                if (feature.centerX() != previousCenter) {
                    // Same three deterministic noise-height queries in every participating chunk.
                    // Using the highest anchor prevents carving into an uphill slope.
                    base = Math.max(chunk.getMinY(), Math.max(terrain.at(feature.centerX(), face + inward * 4),
                            Math.max(terrain.at(Math.floorMod(feature.centerX() - 18, geometry.circumferenceBlocks()), face + inward * 4),
                                     terrain.at(Math.floorMod(feature.centerX() + 18, geometry.circumferenceBlocks()), face + inward * 4))));
                    previousCenter = feature.centerX();
                }
                int height = top - base;
                if (height < 24) continue;
                // Projecting blocks share the wall face's collapse depth.
                for (int d = Math.max(0, -last); d <= Math.max(0, -first); d++) {
                    tops[d] = top - RingWallPattern.topCollapseDepth(style, x, thickness - 1 - d,
                            geometry.circumferenceBlocks(), seed);
                }
                for (int y = base; y < Math.min(top, base + 33); y++) {
                    for (int relief = first; relief <= last; relief++) {
                        if (y >= tops[Math.max(0, -relief)]) continue;
                        int roll = RingIndustrialElements.roll(feature, y - base, height, relief, thickness);
                        if (roll == RingIndustrialElements.UNCHANGED) continue;
                        pos.set(x, y, face + inward * relief);
                        var existing = chunk.getBlockState(pos);
                        // Projections may occupy air only: preserve terrain, foliage, fluids and structures.
                        if (relief > 0 && !existing.isAir()) continue;
                        if (relief <= 0 && !RingGenerationBoundary.isRimMaterial(existing)) continue;
                        var block = roll == RingIndustrialElements.AIR ? Blocks.AIR.defaultBlockState()
                                : RingGenerationBoundary.styledRimBlockForRoll(style, roll);
                        chunk.setBlockState(pos, block, 0);
                    }
                }
            }
        }
    }
}

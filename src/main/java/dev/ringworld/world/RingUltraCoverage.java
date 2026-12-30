package dev.ringworld.world;

import java.util.function.IntUnaryOperator;

/** Extra cover is a disposable view, not part of Atlas identity or persistence. */
public final class RingUltraCoverage {
    private RingUltraCoverage() {}
    public static final int AIR = 1, LEAVES = 2, SNOW = 3, WATER = 4, SNOW_BLOCK = 5, SOLID = 6, THIN = 0;
    public static final int RANGE = 6 * RingVoxelStrip.WIDTH;
    public static final int CELLS = 256;

    public static boolean supported(RingGeometry g) {
        return !g.toroidal() && g.circumferenceBlocks() % RingVoxelStrip.WIDTH == 0
                && g.widthBlocks() <= 1024 && g.circumferenceBlocks() <= 65536;
    }

    public static int center(RingGeometry g, double x) {
        int step = RingVoxelStrip.WIDTH;
        return (int)(g.wrapX(x + step * 0.5) / step) * step;
    }

    public static int radius(RingGeometry g) {
        return Math.min(RANGE, g.circumferenceBlocks() / 2);
    }

    public static boolean contains(RingGeometry g, int center, int x, int z) {
        if (x < 0 || x >= g.circumferenceChunks() || z < g.minChunkZ() || z > g.maxChunkZ()) return false;
        int range = radius(g);
        return Math.floorMod(x * 16 - center + range, g.circumferenceBlocks()) < 2 * range;
    }

    /** At most 96 vertical probes. One foliage run and a single air gap,
     * never an inventory, underground section or a second floor. */
    public static int scan(int top, int minimum, IntUnaryOperator at) {
        if (top < minimum || top < -64 || top >= 447) return 0;
        int first = at.applyAsInt(top);
        if (first == AIR || first == SOLID || first == WATER) return 0;
        int stop = Math.max(minimum, top - 95);
        int y = top, m = first;
        while (m == THIN || m == AIR) {
            if (--y < stop || top - y > 63) return 0;
            m = at.applyAsInt(y);
        }
        int cut = top - y, peak = y;
        boolean snow = m == SNOW;
        if (snow && y > stop) m = at.applyAsInt(--y);
        int kind, depth = 0, gap = 0;
        if (m == LEAVES) {
            do {
                if (--y < stop || peak - y > 63) return 0;
                m = at.applyAsInt(y);
            } while (m == LEAVES);
            depth = peak - y;
            while (m == AIR || m == LEAVES || m == THIN) {
                if (--y < stop) return 0;
                m = at.applyAsInt(y);
            }
            gap = peak - depth - y;
            kind = snow ? 4 : 1;
        } else if (snow || m == SNOW_BLOCK) {
            kind = 3;
        } else if (first == THIN) {
            kind = 2;
        } else return 0;
        return ((top + 65) << 23) | (cut << 17) | (depth << 11) | (gap << 4)
                | (m == WATER ? 8 : 0) | kind;
    }
}

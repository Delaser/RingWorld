package dev.ringworld.world;

/**
 * Translation in the client presentation chart, in blocks. For a full rebase
 * the unit is a multiple of the period and the rotating section grid, so every
 * section keeps its compiled mesh and index. No lap counter is persisted.
 */
public record RingChartShift(int dx, int dz) {
    public static final RingChartShift NONE = new RingChartShift(0, 0);
    public static final int MIN_INTERVAL = 65_536;

    /** A new entity has no resident sections yet. Only the world periods constrain its shift. */
    public static RingChartShift forSpawn(RingGeometry ring, double x, double z, double eyeX, double eyeZ) {
        if (ring == null || !Double.isFinite(x) || !Double.isFinite(z)
                || !Double.isFinite(eyeX) || !Double.isFinite(eyeZ)) return NONE;
        long dx = Math.round(ring.nearestImageX(x, eyeX) - x);
        long dz = Math.round(ring.nearestImageZ(z, eyeZ) - z);
        if (dx != (int) dx || dz != (int) dz || (dx == 0 && dz == 0)) return NONE;
        return new RingChartShift((int) dx, (int) dz);
    }

    public static RingChartShift plan(RingGeometry ring, double x, double z, int grid) {
        if (ring == null || grid <= 0) return NONE;
        int dx = translation(x, ring.circumferenceBlocks(), grid);
        int dz = ring.toroidal() ? translation(z, ring.widthBlocks(), grid) : 0;
        return dx == 0 && dz == 0 ? NONE : new RingChartShift(dx, dz);
    }

    /** Never split a mining action or an unacknowledged client edit between images. */
    public boolean canApply(boolean predicting, boolean awaitingAck, boolean mining) {
        return (dx != 0 || dz != 0) && !predicting && !awaitingAck && !mining;
    }

    private static int translation(double value, int period, int grid) {
        if (!Double.isFinite(value) || Math.abs(value) < MIN_INTERVAL) return 0;
        int a = period / 16;
        int b = grid;
        while (b != 0) {
            int rem = a % b;
            a = b;
            b = rem;
        }
        long unit = (long) period * (grid / a);
        long interval = Math.max(1L, (MIN_INTERVAL + unit - 1) / unit) * unit;
        // Truncate toward zero. A reversal just after shifting must not undo the shift.
        if (Math.abs(value) < interval || Math.abs(value) > Integer.MAX_VALUE) return 0;
        return (int) (-(long) (value / interval) * interval);
    }

    public int chunkX() { return dx / 16; }
    public int chunkZ() { return dz / 16; }
}

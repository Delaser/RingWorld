package dev.ringworld.world;

/** Floor-backed upper intervals. The original format never emits an air gap
 * of zero or one. Reuse those two codes only for elevated manufactured decks.
 * No change to the cell size, water, light, ground height or ordinary crowns. */
public final class RingAtlasDeck {
    public static final int MAX_GAP = 95;
    public static final int MAX_THICKNESS = 8;
    public static final int MAX_RISE = MAX_GAP + MAX_THICKNESS;
    private static final int GRAY = 21;
    private static final int[] SWATCH = {11, GRAY, 13, 8};

    private RingAtlasDeck() { }

    /** A selected lower surface needs its own deck. Ordinary columns keep the Medium footprint. */
    public static boolean samplesLayer(int x, int z, int rise) {
        return rise > 0 || (rise == 0 && footprintCenter(x, z));
    }

    public static boolean footprintCenter(int x, int z) {
        return (x & z & 1) != 0;
    }

    public static int encode(int gap, int thickness, int palette, boolean track) {
        if (gap < 2 || gap > MAX_GAP || thickness < 1 || thickness > 16) return 0;
        if (track) palette = GRAY;
        if (gap <= 31) return 0x8000 | palette << 9 | (thickness - 1) << 5 | gap;
        if (thickness > MAX_THICKNESS) return 0;
        // Six gap bits, three thickness bits, two palette bits. The low
        // bit distinguishes the upper and lower halves of the gap range.
        int swatch = switch (palette) {
            case GRAY, 29, 59 -> 1;
            case 10, 13, 26, 34 -> 2;
            case 8, 14, 3 -> 3;
            default -> 0;
        };
        return 0x8000 | swatch << 13 | (thickness - 1) << 10 | (gap & 31) << 5 | (gap >>> 6);
    }

    // A solid vertical build has no air gap. Keep the actual top as the
    // stored height and carry its measured depth, so the spike filter cannot
    // erase bridge piers. Positive words ending in 1 were never valid crowns.
    public static int support(int depth, boolean track) {
        return depth >= 8 && depth <= 128 ? 1 | (depth - 1) << 5 | (track ? 4096 : 0) : 0;
    }

    static boolean isSupport(int word) { return (word & 0x801f) == 1; }

    private static boolean extended(int word) {
        return (word & 0x8000) != 0 && (word & 31) <= 1;
    }

    static int gap(int word) {
        if (isSupport(word)) return 0;
        return extended(word) ? 32 + ((word >>> 5) & 31) + (word & 1) * 32 : word & 31;
    }

    static int thickness(int word) {
        if (isSupport(word)) return 1 + ((word >>> 5) & 127);
        return extended(word) ? 1 + ((word >>> 10) & 7) : 1 + ((word >>> 5) & 15);
    }

    static int palette(int word) {
        if (isSupport(word)) return (word & 4096) != 0 ? GRAY : 11;
        return extended(word) ? SWATCH[(word >>> 13) & 3] : (word >>> 9) & 63;
    }
}

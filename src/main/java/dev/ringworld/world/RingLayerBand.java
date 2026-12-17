package dev.ringworld.world;

/** Client-local extent of the split-surface Atlas transition. */
public final class RingLayerBand {
    static final float CAP = 8f;

    // Cap U is the material tag. V encodes unwrapped U for each cap
    // vertex. A centred crown starts half a step before zero. Its marker
    // stays above -0.5, clear of the deck interval below -1.
    static float capV(float u, boolean deck, boolean underside) {
        return u + (underside ? 2f : deck ? -2f : 0f);
    }

    // Ordinary terrain V is in [0,1] and wall markers range from -2 to 3.
    // Carry the integral floor in disjoint two-unit intervals, retaining V
    // (including V=1) for the far texture. Decode before interpolation.
    static float groundV(int floor, float v) {
        return 2f * floor + (floor < 0 ? -4f : 4f) + v;
    }

    private RingLayerBand() {}
    public static final float MIN_BAND = 0.5f;
    public static final float MAX_BAND = 2.0f;
    public static final float DEFAULT_BAND = 2.0f;
    private static float bandWidth = DEFAULT_BAND;
    public static float bandWidth() { return bandWidth; }

    // Shared with surface_layers.glsl. At very short view distances a
    // 96-block span pulled tree crowns back into the ground in plain view.
    static final double MIN_SPAN = 288.0;

    public static double drawRangeBlocks(int viewChunks) {
        return drawRangeBlocks(viewChunks, MAX_BAND);
    }

    /** Bound every visible cap in the same frame as the band uniform.
     * Omitting the half-ring clamps is conservative. Both possible ends
     * increase with view distance over the entire supported width range. */
    public static double drawRangeBlocks(int viewChunks, float width) {
        double view = Math.max(16.0, viewChunks * 16.0);
        double start = RingRenderProfile.PROXY_FADE_START_FACTOR * view;
        double liveEnd = Math.max(RingRenderProfile.LIVE_FADE_START_FACTOR * view + 8.0,
                RingRenderProfile.LIVE_FADE_END_FACTOR * view);
        // Keep a block for float rounding in addition to the renderer's
        // extra segment for faces straddling a draw boundary.
        return start + width * Math.max(MIN_SPAN, 1.4 * liveEnd - start) + 1.0;
    }

    public static void setBandWidth(float width) {
        if (!Float.isFinite(width) || width < MIN_BAND || width > MAX_BAND)
            throw new IllegalArgumentException("Layer band width out of range");
        bandWidth = width;
    }

}

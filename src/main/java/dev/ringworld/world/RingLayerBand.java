package dev.ringworld.world;

/** Client-local extent of the split-surface Atlas transition. */
public final class RingLayerBand {
    static final float CAP = 8f;

    // Cap U is the existing material tag. Carry the true U in V so the
    // vertex shader can differentiate roofs, raised decks and undersides
    // without an extra attribute. Decode only on cap vertices.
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

    /** Conservative CPU bound for ring_layer_weight, including the minimum
     * 96-block span at short distances. The shader applies the current width. */
    public static double drawRangeBlocks(int viewChunks) {
        double view = viewChunks * 16.0;
        return Math.max(3.0 * view, RingRenderProfile.PROXY_FADE_START_FACTOR * view + MAX_BAND * 96.0);
    }

    public static void setBandWidth(float width) {
        if (!Float.isFinite(width) || width < MIN_BAND || width > MAX_BAND)
            throw new IllegalArgumentException("Layer band width out of range");
        bandWidth = width;
    }

}

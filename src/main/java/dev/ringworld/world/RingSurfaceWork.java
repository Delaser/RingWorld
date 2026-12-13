package dev.ringworld.world;

/**
 * Owned by the serial texture worker for one render generation. The client
 * hands it immutable source snapshots. Local updates require a one-block,
 * one-texel layout. Other layouts keep the general sampler.
 */
public final class RingSurfaceWork {
    // At most 16 MiB of pixels and 12 MiB of Medium data on the default ring.
    // The source is shared copy-on-write. Bound retention on small heaps too.
    private static final long MAX_CELLS = Math.min(4_194_304L, Runtime.getRuntime().maxMemory() / 512);
    private RingTerrainAtlas previousSource;
    private Prepared previous;
    private RingLodQuality previousQuality;
    private RingTerrainPreview previousPreview;

    /** Read-only results. No native image or mutable world is held by the worker. */
    public record Prepared(RingTerrainAtlas display, int[] pixels, int updatedTexels) { }

    public Prepared prepare(RingTerrainAtlas source, RingLodQuality quality, int width, int height,
                            RingTerrainPreview preview) {
        int cells = Math.multiplyExact(width, height);
        boolean eligible = cells <= MAX_CELLS && source.sampleStep() == 1
                && source.columns() == width && source.rows() == height
                && (quality == RingLodQuality.HIGH || quality == RingLodQuality.MEDIUM);
        // Incomplete textures sample the source directly, even on Medium. A
        // new seed preview replaces every missing cell. Completion switches to
        // the detailed sampler and must likewise invalidate the entire frame.
        boolean medium = source.isComplete() && quality == RingLodQuality.MEDIUM;
        RingTerrainPreview fallback = source.isComplete() ? null : preview;
        if (eligible && previous != null && previousQuality == quality && previousPreview == fallback) {
            var changed = source.changesSince(previousSource, cells / 16);
            if (changed != null) {
                var affected = RingSurfacePixels.affected(changed, width, height, medium);
                int count = affected.cardinality();
                if (count < cells / 6) {
                    var display = medium ? quality.refresh(source, previous.display(), changed) : source;
                    var pixels = RingSurfacePixels.refresh(display, source, previous.pixels(), affected, fallback);
                    previousSource = source.snapshot();
                    previous = new Prepared(display, pixels, count);
                    return previous;
                }
            }
        }
        previous = null;
        previousSource = null;
        previousPreview = null;
        var display = quality != null && source.isComplete() && quality.sampleStep() > source.sampleStep()
                ? quality.displaySnapshot(source) : source;
        var result = new Prepared(display, RingSurfacePixels.build(display, source, width, height, preview), cells);
        if (eligible) {
            previousSource = source.snapshot();
            previousQuality = quality;
            previousPreview = fallback;
            previous = result;
        }
        return result;
    }
}

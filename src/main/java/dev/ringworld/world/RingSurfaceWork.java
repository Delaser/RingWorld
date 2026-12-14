package dev.ringworld.world;

/**
 * Owned by the serial texture worker for one render generation. The client
 * hands it immutable source snapshots. Local updates require one-block
 * sources and either one or two blocks per texel along X. Other layouts
 * keep the general sampler.
 */
public final class RingSurfaceWork {
    // At most 16 MiB of pixels and 12 MiB of Medium data on the default ring.
    // Large uses 32 MiB of pixels plus 48 MiB for its Medium display grid.
    // Only retain that size on heaps of at least 4 GiB. The source pages
    // are copy-on-write and shared with the client Atlas until an edit.
    private static final long MAX_CELLS = Math.min(8_388_608L, Runtime.getRuntime().maxMemory() / 512);
    private RingTerrainAtlas previousSource;
    private Prepared previous;
    private RingTerrainAtlas.SurfaceKeys meshKeys;
    private RingSurfacePatch.Columns columns;
    private RingLodQuality previousQuality;
    private RingTerrainPreview previousPreview;
    private RingTerrainPreview rawPreview;
    private RingTerrainPreview filteredPreview;

    /** Read-only results. No native image or mutable world is held by the worker. */
    public record Prepared(RingTerrainAtlas display, int[] pixels, int updatedTexels) { }

    /** Lets the staging cache share the same source array and memory limit. */
    public boolean retains(Prepared frame) { return previous != null && frame == previous; }

    /** Page identities exist only for complete, incrementally tracked displays. */
    public RingSurfacePatch.Input meshInput(Prepared frame, int pageSize, int vertexArgb,
                                            RingSurfacePatch displayed) {
        return columns == null || !retains(frame) ? null
                : new RingSurfacePatch.Input(frame.display(), columns, pageSize, vertexArgb, displayed);
    }

    /** Resolve geometry only for complete images. Retain page keys under the
     * same memory and layout limits as the incremental pixel work. */
    public RingSurfaceBuildSnapshot prepareMeshSnapshot(Prepared frame, int revision, int rimThickness) {
        var snapshot = new RingSurfaceBuildSnapshot(frame.display(), revision);
        if (frame != previous || !frame.display().isComplete()) {
            meshKeys = null;
            return snapshot.resolveDetailedHeightFingerprint(rimThickness);
        }
        if (meshKeys == null) meshKeys = new RingTerrainAtlas.SurfaceKeys();
        return snapshot.resolveDetailedHeightFingerprint(() -> meshKeys.resolve(frame.display(), rimThickness));
    }

    /** Filter a coarse preview once on this worker. Incoming cells still own
     * their exact colour and height. Drop the temporary grid at completion. */
    public Prepared prepareDisplay(RingTerrainAtlas source, RingLodQuality quality, int width, int height,
                                   RingTerrainPreview preview) {
        if (source.isComplete()) preview = null;
        if (preview != rawPreview) {
            filteredPreview = preview == null ? null : preview.forDisplay();
            rawPreview = preview;
        }
        return prepare(source, quality, width, height, filteredPreview);
    }

    public Prepared prepare(RingTerrainAtlas source, RingLodQuality quality, int width, int height,
                            RingTerrainPreview preview) {
        int cells = Math.multiplyExact(width, height);
        boolean pairs = quality == RingLodQuality.MEDIUM && source.columns() == 2L * width;
        boolean eligible = cells <= MAX_CELLS && source.sampleStep() == 1
                && (pairs || source.columns() == width) && source.rows() == height
                && (quality == RingLodQuality.HIGH || quality == RingLodQuality.MEDIUM);
        // Incomplete textures sample the source directly, even on Medium. A
        // new seed preview replaces every missing cell. Completion switches to
        // the detailed sampler and must likewise invalidate the entire frame.
        boolean medium = source.isComplete() && quality == RingLodQuality.MEDIUM;
        RingTerrainPreview fallback = source.isComplete() ? null : preview;
        if (eligible && previous != null && previous.pixels().length == cells
                && previousQuality == quality && previousPreview == fallback) {
            var changed = source.changesSince(previousSource, cells / 16);
            if (changed != null) {
                var affected = RingSurfacePixels.affected(changed, width, height, medium, pairs);
                int count = affected.cardinality();
                if (count < cells / 6) {
                    var display = medium ? quality.refresh(source, previous.display(), changed) : source;
                    var pixels = RingSurfacePixels.refresh(display, source, previous.pixels(), affected, fallback, pairs);
                    if (columns != null) columns = columns.advance(changed);
                    previousSource = source.snapshot();
                    previous = new Prepared(display, pixels, count);
                    return previous;
                }
            }
        }
        meshKeys = null;
        previous = null;
        previousSource = null;
        columns = null;
        previousPreview = null;
        var display = quality != null && source.isComplete() && quality.sampleStep() > source.sampleStep()
                ? quality.displaySnapshot(source) : source;
        var result = new Prepared(display, RingSurfacePixels.build(display, source, width, height, preview), cells);
        if (eligible) {
            if (source.isComplete()) columns = new RingSurfacePatch.Columns(source.columns());
            previousSource = source.snapshot();
            previousQuality = quality;
            previousPreview = fallback;
            previous = result;
        }
        return result;
    }
}

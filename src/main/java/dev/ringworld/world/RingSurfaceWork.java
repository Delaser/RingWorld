package dev.ringworld.world;

/**
 * Owned by the serial texture worker for one render generation. The client
 * hands it immutable source snapshots. Aligned one-block sources use
 * direct texel updates. Other grids reuse the full sampler locally.
 */
public final class RingSurfaceWork {
    // At most 16 MiB of pixels and 12 MiB of Medium data on the default ring.
    // Large uses 32 MiB of pixels plus 48 MiB for its Medium display grid,
    // or 64 MiB of pixels for direct High with no separate display grid.
    // Only retain that size on heaps of at least 4 GiB. The source pages
    // are copy-on-write and shared with the client Atlas until an edit.
    private static final long MAX_CELLS = Math.min(8_388_608L, Runtime.getRuntime().maxMemory() / 512);
    private final long incrementalLimit;
    private final long scratchLimit;
    private RingSurfacePlaceholder.Surface scratch;

    public RingSurfaceWork() { this(MAX_CELLS, 0); }

    /**
     * Only for the serial upload worker. For a full rebuild of an incomplete
     * image, consume the borrowed pixels before the next prepare call. They
     * must never be published to the GPU thread or held as a prior frame.
     * Bound the two arrays together to 1/16 of the heap and at most 64 MiB.
     */
    public static RingSurfaceWork forTextureStaging() {
        return new RingSurfaceWork(MAX_CELLS, Math.min(8_388_608L, Runtime.getRuntime().maxMemory() / 128));
    }

    RingSurfaceWork(long incrementalLimit, long scratchLimit) {
        this.incrementalLimit = incrementalLimit;
        this.scratchLimit = scratchLimit;
    }

    private RingTerrainAtlas previousSource;
    private Prepared previous;
    private int previousWidth;
    private RingTerrainAtlas.SurfaceKeys meshKeys;
    private RingSurfacePatch.Columns columns;
    private RingLodQuality previousQuality;
    private RingTerrainPreview previousPreview;
    private RingTerrainPreview rawPreview;
    private RingTerrainPreview filteredPreview;

    /** Read-only results. Only forTextureStaging() may borrow pixels for one build. */
    public record Prepared(RingTerrainAtlas display, int[] pixels, int updatedTexels) { }

    /** Lets the staging cache share the same source array and memory limit. */
    public boolean retains(Prepared frame) { return previous != null && frame == previous; }

    /** Include colour-only edits even when the ordinary height mesh is retained. */
    public RingSurfacePatch.Columns stripKeys(Prepared frame) {
        return retains(frame) ? columns : null;
    }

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
        boolean complete = source.isComplete();
        boolean pairs = source.columns() == 2L * width;
        boolean direct = source.sampleStep() == 1 && source.rows() == height
                && ((source.columns() == width && (!complete || quality != RingLodQuality.LOW))
                    || (pairs && (!complete || quality == RingLodQuality.MEDIUM)));
        // A complete one-to-one High image shares its display grid with the
        // source. Its extra pixels cost less than the Medium grid they replace.
        // Keep the same source bound, including on smaller heaps.
        boolean directHigh = complete && (quality == RingLodQuality.HIGH || quality == RingLodQuality.ULTRA) && direct;
        boolean eligible = quality != null && source.cellCount() <= 2 * incrementalLimit
                && (cells <= incrementalLimit || directHigh);
        // Kept frames and their GPU mip staging require immutable pixels.
        // The large, untracked path copies to native images before returning.
        if (complete || eligible || cells > scratchLimit) {
            scratch = null;
        } else if (scratch == null || scratch.columns() != width || scratch.rows() != height) {
            scratch = new RingSurfacePlaceholder.Surface(width, height, new int[cells], new float[cells]);
        }
        // A new seed preview replaces every missing cell. Completion switches
        // to the detailed sampler and must likewise invalidate the entire frame.
        RingTerrainPreview fallback = complete ? null : preview;
        if (eligible && previous != null && previousWidth == width && previous.pixels().length == cells
                && previousQuality == quality && previousPreview == fallback) {
            var changed = source.changesSince(previousSource, cells / 16);
            if (changed != null) {
                var old = previous.display();
                var samples = quality.changedSamples(source, old, changed);
                var grid = RingSurfacePixels.sourceRelief(old, source) ? source : old;
                var affected = direct
                        ? RingSurfacePixels.affected(changed, width, height,
                                complete && quality == RingLodQuality.MEDIUM, pairs)
                        : RingSurfacePixels.resampledArea(grid == source ? changed : samples,
                                grid.columns(), grid.rows(), width, height);
                int count = affected.cardinality();
                if (count < cells / (direct ? 6 : 8)) {
                    var display = old.sampleStep() > source.sampleStep()
                            ? quality.refreshSamples(source, old, samples) : source;
                    var pixels = direct
                            ? RingSurfacePixels.refresh(display, source, previous.pixels(), affected, fallback, pairs)
                            : RingSurfacePixels.resample(display, source, previous.pixels(), affected, fallback, width, height);
                    if (columns != null) columns = columns.advance(changed, samples, old, display);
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
        var result = new Prepared(display, RingSurfacePixels.build(display, source, width, height, preview, scratch), cells);
        if (eligible) {
            if (complete && source.sampleStep() == 1) columns = new RingSurfacePatch.Columns(source.columns());
            previousWidth = width;
            previousSource = source.snapshot();
            previousQuality = quality;
            previousPreview = fallback;
            previous = result;
        }
        return result;
    }
}

package dev.ringworld.world;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Ground triangles are ordered along the ring. An unchanged whole page
 * can stay on the GPU if the input columns that feed it are unchanged.
 * The final ground page, rims and variable-length layers are always built.
 */
public final class RingSurfacePatch {
    static final RingSurfacePatch FULL = new RingSurfacePatch(null, null, 0, new BitSet());
    private static final int GROUP = 16;

    /** One identity per 16 one-block source columns. Advancing a worker
     * does not imply publication. Compare against the actual displayed
     * identities, even after skipped revisions or an abandoned upload. */
    static final class Columns {
        private final Object[] groups;

        Columns(int width) {
            if (width <= 0 || width % GROUP != 0) throw new IllegalArgumentException("source width");
            groups = new Object[width / GROUP];
            Arrays.fill(groups, new Object());
        }

        private Columns(Object[] groups) { this.groups = groups; }

        Columns advance(BitSet changes) {
            if (changes.isEmpty()) return this;
            var next = groups.clone();
            Object stamp = new Object();
            int width = groups.length * GROUP;
            for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1)) {
                next[(i % width) / GROUP] = stamp;
            }
            return new Columns(next);
        }
    }

    /** Short-lived worker input. The published patch keeps no atlas or previous patch. */
    public static final class Input {
        private final RingTerrainAtlas atlas;
        private final Columns columns;
        private final int pageSize;
        private final int color;
        private final RingSurfacePatch displayed;

        Input(RingTerrainAtlas atlas, Columns columns, int pageSize, int color, RingSurfacePatch displayed) {
            this.atlas = atlas;
            this.columns = columns;
            this.pageSize = pageSize;
            this.color = color;
            this.displayed = displayed;
        }
    }

    private record Layout(int segments, int bands, int step, boolean medium, double referenceY,
                          boolean bridge, int rimThickness, int vertexArgb, int pageSize) { }

    private final Columns columns;
    private final Layout layout;
    private final int segmentsPerPage;
    private final BitSet skipped;

    private RingSurfacePatch(Columns columns, Layout layout, int segmentsPerPage, BitSet skipped) {
        this.columns = columns;
        this.layout = layout;
        this.segmentsPerPage = segmentsPerPage;
        this.skipped = skipped;
    }

    static RingSurfacePatch plan(Input input, RingTerrainAtlas atlas, int segments, int bands,
                                 boolean detailed, boolean medium, double referenceY, boolean bridge, int rimThickness) {
        if (input == null || input.atlas != atlas || !detailed || !atlas.isComplete()
                || input.pageSize <= 0 || input.pageSize % (bands * 6) != 0) return FULL;
        int perPage = input.pageSize / (bands * 6);
        if (segments <= perPage) return FULL;
        Layout layout = new Layout(segments, bands, atlas.sampleStep(), medium,
                referenceY, bridge, rimThickness, input.color, input.pageSize);
        RingSurfacePatch prior = input.displayed;
        BitSet skip = new BitSet();
        Object[] current = input.columns.groups;
        if (prior != null && layout.equals(prior.layout) && current.length == prior.columns.groups.length) {
            // Always pack a nonempty tail, including meshes without walls.
            skip.set(0, (segments - 1) / perPage);
            for (int group = 0; group < current.length && !skip.isEmpty(); group++) {
                if (current[group] == prior.columns.groups[group]) continue;
                // Mesh segments are at least one display cell wide. Two
                // segments either side cover both incident triangles, the
                // bilinear footprint and the Medium 2x2 material reduction.
                int start = (int)((long)group * segments / current.length);
                int end = (int)(((long)(group + 1) * segments - 1) / current.length);
                for (int s = start - 2; s <= end + 2; s++) {
                    skip.clear(Math.floorMod(s, segments) / perPage);
                }
            }
        }
        return new RingSurfacePatch(input.columns, layout, perPage, skip);
    }

    boolean skipsSegment(int segment) {
        return !skipped.isEmpty() && skipped.get(segment / segmentsPerPage);
    }

    boolean skipsInterior(int column, int segments) {
        return column > 0 && column < segments && skipsSegment(column - 1) && skipsSegment(column);
    }

    public boolean skipsPage(int page) { return skipped.get(page); }
    public int skippedPages() { return skipped.cardinality(); }
    int skippedVertices() { return layout == null ? 0 : skippedPages() * layout.pageSize(); }
}

package dev.ringworld.world;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Ground and wall triangles are ordered along the ring. An unchanged whole page
 * can stay on the GPU if the input columns that feed it are unchanged.
 * The final page and variable-length layers are always built.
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
                          double wallTop, int wallHeight, RingWallStyle style, long seed,
                          int vertexArgb, int pageSize) { }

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
                                 boolean detailed, boolean medium, double referenceY,
                                 double wallTop, int wallHeight, RingWallStyle style, long seed) {
        if (input == null || input.atlas != atlas || !detailed || !atlas.isComplete()
                || input.pageSize <= 0 || input.pageSize % (bands * 6) != 0) return FULL;
        int perPage = input.pageSize / (bands * 6);
        if (segments <= perPage) return FULL;
        Layout layout = new Layout(segments, bands, atlas.sampleStep(), medium,
                referenceY, wallTop, wallHeight, style, seed, input.color, input.pageSize);
        RingSurfacePatch prior = input.displayed;
        BitSet skip = new BitSet();
        Object[] current = input.columns.groups;
        if (prior != null && layout.equals(prior.layout) && current.length == prior.columns.groups.length) {
            // Always pack a nonempty tail, including meshes without walls.
            int ground = Math.multiplyExact(segments, bands * 6);
            int wallStride = wallHeight > 0 ? RingSurfaceMesh.wallVerticesPerSegment(style) : 0;
            int fixed = Math.addExact(ground, Math.multiplyExact(segments, wallStride));
            skip.set(0, (fixed - 1) / input.pageSize);
            for (int group = 0; group < current.length && !skip.isEmpty(); group++) {
                if (current[group] == prior.columns.groups[group]) continue;
                // Mesh segments are at least one display cell wide. Two
                // segments either side cover both incident triangles, the
                // bilinear footprint and the Medium 2x2 material reduction.
                int start = (int)((long)group * segments / current.length);
                int end = (int)(((long)(group + 1) * segments - 1) / current.length);
                for (int s = start - 2; s <= end + 2; s++) {
                    int segment = Math.floorMod(s, segments);
                    skip.clear(segment / perPage);
                    if (wallStride != 0) {
                        // Each rim segment includes both terrain edges. A page
                        // boundary can pass through its sequence of quads.
                        int offset = ground + segment * wallStride;
                        skip.clear(offset / input.pageSize, (offset + wallStride - 1) / input.pageSize + 1);
                    }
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

    /** Both bridge segments that share a crest point must be wholly retained. */
    boolean skipsCrest(int column, int segments, int stride) {
        if (skipped.isEmpty()) return false;
        int ground = segments * layout.bands() * 6;
        int start = ground + Math.max(0, column - 1) * stride;
        int end = ground + Math.min(segments, column + 1) * stride;
        return skipped.nextClearBit(start / layout.pageSize()) > (end - 1) / layout.pageSize();
    }

    /** A boundary segment may contribute to two pages with different owners. */
    RingSurfaceMesh.VertexConsumer wallConsumer(RingSurfaceMesh.VertexConsumer out, int start, int count) {
        if (skipped.isEmpty()) return out;
        int page = layout.pageSize();
        int first = start / page, last = (start + count - 1) / page;
        if (first == last) return skipped.get(first) ? null : out;
        if (skipped.nextClearBit(first) > last) return null;
        return new RingSurfaceMesh.VertexConsumer() {
            private int index = start;

            @Override public void sideColor(int rgb) { out.sideColor(rgb); }
            @Override public void vertex(float x, float y, float z, float u, float v) {
                if (!skipped.get(index++ / page)) out.vertex(x, y, z, u, v);
            }
        };
    }

    public boolean skipsPage(int page) { return skipped.get(page); }
    public int skippedPages() { return skipped.cardinality(); }
    int skippedVertices() { return layout == null ? 0 : skippedPages() * layout.pageSize(); }
}

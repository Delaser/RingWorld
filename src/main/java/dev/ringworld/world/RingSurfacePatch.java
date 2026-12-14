package dev.ringworld.world;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Ground and wall triangles are ordered along the ring. An unchanged whole page
 * can stay on the GPU if the input columns that feed it are unchanged.
 * Split faces can share the final pages when every input to their
 * variable-length geometry still matches the displayed snapshot.
 */
public final class RingSurfacePatch {
    static final RingSurfacePatch FULL = new RingSurfacePatch(null, null, 0, new BitSet(), null);
    private static final int GROUP = 16;

    /** One identity per 16 one-block source columns. Advancing a worker
     * does not imply publication. Compare against the actual displayed
     * identities, even after skipped revisions or an abandoned upload. */
    static final class Columns {
        private final Object[] groups;
        private final Object layerStamp;

        Columns(int width) {
            if (width <= 0 || width % GROUP != 0) throw new IllegalArgumentException("source width");
            groups = new Object[width / GROUP];
            Arrays.fill(groups, new Object());
            layerStamp = new Object();
        }

        private Columns(Object[] groups, Object layerStamp) {
            this.groups = groups;
            this.layerStamp = layerStamp;
        }

        Columns advance(BitSet changes, BitSet samples, RingTerrainAtlas before, RingTerrainAtlas after) {
            if (changes.isEmpty()) return this;
            var next = groups.clone();
            Object stamp = new Object();
            int width = groups.length * GROUP;
            for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1)) {
                next[(i % width) / GROUP] = stamp;
            }
            // A changed colour or height matters to split faces only where
            // there is a saved vertical interval. Check both ends of a removal.
            if (after.sampleStep() <= RingLodQuality.MEDIUM.sampleStep()) {
                for (int i = samples.nextSetBit(0); i >= 0; i = samples.nextSetBit(i + 1)) {
                    int x = i % after.columns(), z = i / after.columns();
                    int layer = after.cellLayer(x, z);
                    boolean changedFace = layer != 0 && (before.cellHeight(x, z) != after.cellHeight(x, z)
                            || before.cellColor(x, z) != after.cellColor(x, z));
                    if (changedFace || layer != before.cellLayer(x, z)) {
                        return new Columns(next, stamp);
                    }
                }
            }
            return new Columns(next, layerStamp);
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

    private record Layout(int segments, int bands, int step, boolean splitDetail, double referenceY,
                          double wallTop, int wallHeight, RingWallStyle style, long seed,
                          int vertexArgb, int pageSize) { }

    private final Columns columns;
    private final Layout layout;
    private final int segmentsPerPage;
    private final BitSet skipped;
    private final int[] layerOffsets;

    private RingSurfacePatch(Columns columns, Layout layout, int segmentsPerPage, BitSet skipped, int[] layerOffsets) {
        this.columns = columns;
        this.layout = layout;
        this.segmentsPerPage = segmentsPerPage;
        this.skipped = skipped;
        this.layerOffsets = layerOffsets;
    }

    static RingSurfacePatch plan(Input input, RingTerrainAtlas atlas, int segments, int bands,
                                 boolean detailed, boolean splitDetail, double referenceY,
                                 double wallTop, int wallHeight, RingWallStyle style, long seed) {
        if (input == null || input.atlas != atlas || !detailed || !atlas.isComplete()
                || input.pageSize <= 0 || input.pageSize % (bands * 6) != 0) return FULL;
        int perPage = input.pageSize / (bands * 6);
        if (segments <= perPage) return FULL;
        Layout layout = new Layout(segments, bands, atlas.sampleStep(), splitDetail,
                referenceY, wallTop, wallHeight, style, seed, input.color, input.pageSize);
        RingSurfacePatch prior = input.displayed;
        BitSet skip = new BitSet();
        Object[] current = input.columns.groups;
        if (prior != null && layout.equals(prior.layout) && current.length == prior.columns.groups.length) {
            // Complete fixed pages can remain in place even at the last crest.
            int ground = Math.multiplyExact(segments, bands * 6);
            int wallStride = wallHeight > 0 ? RingSurfaceMesh.wallVerticesPerSegment(style) : 0;
            int fixed = Math.addExact(ground, Math.multiplyExact(segments, wallStride));
            skip.set(0, fixed / input.pageSize);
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
            // The allocator needs at least one packed page. Leave the final
            // fixed page when nothing else changed and there is no mixed page.
            if (skip.cardinality() * input.pageSize == fixed) skip.clear(fixed / input.pageSize - 1);
            // A stable stamp proves even the variable-length split surfaces
            // and their side occlusion are unchanged. Keep only the pure suffix.
            if (prior.layerOffsets != null && prior.columns.layerStamp == input.columns.layerStamp) {
                int first = Math.ceilDiv(fixed, input.pageSize);
                int end = Math.ceilDiv(prior.layerOffsets[prior.layerOffsets.length - 1], input.pageSize);
                if (end > first) {
                    skip.set(first, end);
                    return new RingSurfacePatch(input.columns, layout, perPage, skip, prior.layerOffsets);
                }
            }
        }
        return new RingSurfacePatch(input.columns, layout, perPage, skip, null);
    }

    /** Keep prefix sums independently of the array handed to the adapter. */
    RingSurfacePatch withLayers(int[] offsets) {
        if (layout == null || layerOffsets != null) return this;
        return new RingSurfacePatch(columns, layout, segmentsPerPage, skipped, offsets.clone());
    }

    int[] reusableOffsets() { return layerOffsets == null ? null : layerOffsets.clone(); }

    boolean retainsAllLayers() {
        return layerOffsets != null && skipsLayer(layerOffsets[0]);
    }

    boolean skipsLayer(int start) {
        return layerOffsets != null && skipped.get(start / layout.pageSize());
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

    /** A wall or crown segment may contribute to pages with different owners. */
    RingSurfaceMesh.VertexConsumer rangeConsumer(RingSurfaceMesh.VertexConsumer out, int start, int count) {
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
    int skippedVertices() {
        if (layout == null) return 0;
        int page = layout.pageSize(), count = skippedPages() * page;
        if (layerOffsets != null) {
            int end = layerOffsets[layerOffsets.length - 1];
            if (skipsLayer(end - 1)) count -= (page - end % page) % page;
        }
        return count;
    }
}

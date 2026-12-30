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
    public static final RingSurfacePatch FULL = new RingSurfacePatch(null, null, 0, new BitSet(), null);
    private static final int GROUP = 16;

    /** One identity per 16 one-block source columns. Advancing a worker
     * does not imply publication. Compare against the actual displayed
     * identities, even after skipped revisions or an abandoned upload. */
    public static final class Columns {
        /** Include the two transition neighbours, even across X=0. */
        public boolean sameStrip(Columns other, int start, int blocks) {
            if (other == this) return true;
            if (other == null || groups.length != other.groups.length) return false;
            for (int i = Math.floorDiv(start - 2, GROUP); i <= (start + blocks + 1) / GROUP; i++) {
                int k = Math.floorMod(i, groups.length);
                if (groups[k] != other.groups[k]) return false;
            }
            return true;
        }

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
                // Include the three-column crest stencil and the four-cell
                // shoulder probe plus bilinear support. Low probes one cell either way.
                int margin = splitDetail && atlas.sampleStep() <= 2 ? 5
                        : atlas.sampleStep() == RingLodQuality.LOW.sampleStep() ? 3 : 2;
                for (int s = start - margin; s <= end + margin; s++) {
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
                int first = ceilDiv(fixed, input.pageSize);
                int end = ceilDiv(prior.layerOffsets[prior.layerOffsets.length - 1], input.pageSize);
                if (end > first) {
                    skip.set(first, end);
                    return new RingSurfacePatch(input.columns, layout, perPage, skip, prior.layerOffsets);
                }
            }
        }
        return new RingSurfacePatch(input.columns, layout, perPage, skip, null);
    }

    /** Keep prefix sums independently of the array handed to the adapter. */
    RingSurfacePatch withLayers(int[] offsets, Input input) {
        if (layout == null || layerOffsets != null) return this;
        BitSet kept = skipped;
        RingSurfacePatch prior = input.displayed;
        if (prior != null && layout.equals(prior.layout) && prior.layerOffsets != null
                && prior.layerOffsets.length == offsets.length
                && prior.columns.groups.length == columns.groups.length) {
            kept = retainLayerPages(prior, offsets);
        }
        return new RingSurfacePatch(columns, layout, segmentsPerPage, kept, offsets.clone());
    }

    /**
     * A local change may leave earlier and later roof pages intact. Interval
     * lengths alone are insufficient. Keep a page only if every triangle
     * covering it still has both the same inputs and the same absolute offset.
     */
    private BitSet retainLayerPages(RingSurfacePatch prior, int[] offsets) {
        int count = offsets.length - 1;
        int[] old = prior.layerOffsets;
        int page = layout.pageSize();
        int first = ceilDiv(offsets[0], page);
        // Only the same terminal length permits reuse of a partial tail.
        int last = offsets[count] == old[count] ? ceilDiv(offsets[count], page)
                : Math.min(old[count], offsets[count]) / page;
        if (last <= first) return skipped;
        BitSet dirty = new BitSet(count);
        int groups = columns.groups.length;
        for (int group = 0; group < groups; group++) {
            if (columns.groups[group] == prior.columns.groups[group]) continue;
            // One column for rounding to the captured two-block footprint
            // and one for the side and shadow of its immediate neighbour.
            int lo = (int)((long)group * count / groups);
            int hi = (int)(((long)(group + 1) * count - 1) / groups);
            for (int i = lo - 2; i <= hi + 2; i++) dirty.set(Math.floorMod(i, count));
        }
        BitSet keep = (BitSet)skipped.clone();
        keep.set(first, last);
        for (int x = 0; x < count; x++) {
            int from = offsets[x], to = offsets[x + 1];
            if (from == to || (!dirty.get(x) && from == old[x] && to == old[x + 1])) continue;
            keep.clear(from / page, ceilDiv(to, page));
        }
        return keep;
    }

    int[] reusableOffsets() { return layerOffsets == null ? null : layerOffsets.clone(); }

    /** During planning, a reusable suffix starts on the first pure
     * layer page. A column touching the mixed page still needs geometry. */
    int layerPrefix() {
        if (layerOffsets == null) return Integer.MAX_VALUE;
        int page = layout.pageSize();
        int limit = ceilDiv(layerOffsets[0], page) * page;
        int x = 0;
        while (x < layerOffsets.length - 1 && layerOffsets[x] < limit) x++;
        return x;
    }

    private boolean skipsLayer(int start) {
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

            @Override public void intrinsic(float x, float y, float z) {
                if (!skipped.get(index / page)) out.intrinsic(x, y, z);
            }
            @Override public void underlayDrop(int blocks) {
                if (!skipped.get(index / page)) out.underlayDrop(blocks);
            }
            @Override public void sideColor(int rgb) { out.sideColor(rgb); }
            @Override public void structure(boolean persistent) { out.structure(persistent); }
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

    private static int ceilDiv(long n, int d) { return Math.toIntExact(-Math.floorDiv(-n, d)); }
}

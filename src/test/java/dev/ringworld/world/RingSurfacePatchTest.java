package dev.ringworld.world;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfacePatchTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);
    private static final int ARGB = 0xff324455;

    @Test void lowPatchRetainsUnchangedPagesThroughSkippedRevisions() {
        check(RING, RingLodQuality.LOW);
    }

    @Test void mediumPatchRetainsUnchangedPagesThroughSkippedRevisions() {
        check(RING, RingLodQuality.MEDIUM);
    }

    @Test void highPatchRetainsUnchangedPagesThroughSkippedRevisions() {
        check(RING, RingLodQuality.HIGH);
    }

    @Test void customGridPreservesShortTailAndCanonicalColumns() {
        var geometry = new RingGeometry(144, 2080);
        for (int step : new int[]{1, 2, 4, 8, 16}) {
            var atlas = new RingTerrainAtlas(geometry, 51, step);
            int width = atlas.columns();
            for (int col : new int[]{Integer.MIN_VALUE, -width - 1, -width, -1, 0,
                    1, width - 1, width, width + 1, Integer.MAX_VALUE}) {
                assertEquals(Math.floorMod(col, width), atlas.wrapColumn(col));
            }
        }
        check(geometry, RingLodQuality.MEDIUM);
    }

    @Test void splitLayersRetainAWholePageAndShortTail() {
        checkLayers(32, RingLodQuality.MEDIUM);
    }

    @Test void mixedWallAndLayerPageIsAlwaysPacked() {
        checkLayers(30, RingLodQuality.MEDIUM);
    }

    @Test void highLayerDrawOffsetsUseTheirOwnColumnCount() {
        checkLayers(32, RingLodQuality.HIGH);
    }

    @Test void highMixedWallPageIncludesTheCorrectPrefixAfterEdits() {
        checkLayers(30, RingLodQuality.HIGH);
    }

    private static void checkLayers(int segmentsPerPage, RingLodQuality quality) {
        var atlas = new RingTerrainAtlas(RING, 79);
        var profile = quality.profile(RING, 128);
        int page = profile.widthBands() * 6 * segmentsPerPage;
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            boolean crown = (x & z & 1) != 0 && z > 52 && z < 72;
            atlas.putCell(x, z, crown ? 78 + (x / 8) % 3 : 64,
                    0x325626, 0, 0x325626, 0, crown ? 0x0267 : 0);
        }
        var work = new RingSurfaceWork();
        var first = work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        var original = mesh(first, profile, quality, work.meshInput(first, page, ARGB, null));
        int[] old = reconstruct(original, page, new int[0]);
        int start = original.layerOffsets()[0];
        int firstPure = ceilDiv(start, page);
        int last = (original.vertexCount() - 1) / page;
        assertTrue(last > firstPure);
        assertEquals(segmentsPerPage == 32, start % page == 0);

        // A consumer of the draw offsets must not be able to corrupt the retained plan.
        Arrays.fill(original.layerOffsets(), -1);
        atlas.putCell(1, 21, 95, 0x884433);
        var next = work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        var retained = mesh(next, profile, quality, work.meshInput(next, page, ARGB, original.patch()));
        for (int p = firstPure; p <= last; p++) assertTrue(retained.patch().skipsPage(p));
        if (start % page != 0) assertFalse(retained.patch().skipsPage(start / page));
        var all = mesh(next, profile, quality, null);
        // This becomes the displayed buffer. Later edits must all start from this same state.
        int[] displayed = old.length == retained.vertexCount() * 10 ? old : Arrays.copyOf(old, retained.vertexCount() * 10);
        emit(retained, page, displayed, false);
        assertArrayEquals(all.layerOffsets(), retained.layerOffsets());
        compareFull(all, page, displayed);

        // A tint-only crown edit preserves counts throughout, but its
        // middle page must be rebuilt. A retained prefix cannot stop
        // emission of the changed page or a later shifted section.
        int col = 1023;
        int originalY = 78 + (col / 8) % 3;
        atlas.putCell(col, 63, originalY, 0x765432, 0, 0x325626, 0, 0x0267);
        var tint = work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        var middle = mesh(tint, profile, quality, work.meshInput(tint, page, ARGB, retained.patch()));
        int[] offsets = middle.layerOffsets();
        assertArrayEquals(all.layerOffsets(), offsets);
        assertTrue(middle.patch().skipsPage(firstPure));
        assertTrue(middle.patch().skipsPage(last));
        assertFalse(middle.patch().skipsPage(offsets[(offsets.length - 1) / 2] / page));
        compareFull(mesh(tint, profile, quality, null), page, reconstruct(middle, page, displayed));
        atlas.putCell(col, 63, originalY, 0x325626, 0, 0x325626, 0, 0x0267);

        // A change across X zero can affect the colour, occupancy, or
        // shading of either adjacent column. No intermediate publication.
        for (int change = 0; change < 4; change++) {
            atlas.putCell(2047, 63, change == 1 ? 103 : 78 + (2047 / 8) % 3,
                    change == 0 ? 0xDDEEFF : 0x325626, 0, 0x325626, 0,
                    change == 2 ? 0 : change == 3 ? 0x8247 : 0x0267);
            work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
            atlas.putCell(1097, 25, 65 + change, 0x305544);
            var revised = work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
            var dirty = mesh(revised, profile, quality, work.meshInput(revised, page, ARGB, retained.patch()));
            // The first crown may be in the mixed page. X zero affects
            // that page and the last column, even if the first all-roof
            // page is farther away and its byte range is unchanged.
            assertFalse(dirty.patch().skipsPage(start / page));
            assertFalse(dirty.patch().skipsPage((dirty.vertexCount() - 1) / page));
            if (change == 0 && start % page != 0) assertTrue(dirty.patch().skipsPage(firstPure));
            var rebuilt = mesh(revised, profile, quality, null);
            compareFull(rebuilt, page, reconstruct(dirty, page, displayed));
            assertArrayEquals(rebuilt.layerOffsets(), dirty.layerOffsets());
        }
    }

    private static void check(RingGeometry geometry, RingLodQuality quality) {
        var atlas = new RingTerrainAtlas(geometry, 51);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            atlas.putCell(x, z, 63 + (x / 7 + z / 3) % 12, 0x555555, 3, 0x567890);
        }
        var work = new RingSurfaceWork();
        var profile = quality.profile(geometry, 128);
        int pageSize = profile.widthBands() * 6 * 32;
        var first = work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        var original = mesh(first, profile, quality, work.meshInput(first, pageSize, ARGB, null));
        int[] old = reconstruct(original, pageSize, new int[0]);
        assertEquals(0, original.patch().skippedPages());

        // The worker prepares an edit that never reaches the GPU.
        atlas.putCell(511, 31, 94, 0x777777, 7, 0x454520, 0, 0x0206);
        atlas.putCell(512, 33, 100, 0x222222, 7, 0x332220, 0);
        work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        // Later edits touch both sides of the wrap, a rim and a different page.
        atlas.putCell(atlas.columns() - 1, 31, 110, 0x111111, 1, 0x005500, 0, 0x8210);
        atlas.putCell(0, 31, 58, 0x112222, 0, 0x112222, 15);
        atlas.putCell(1333, 5, 120, 0xff0000, 0, 0x00ff00, 0);
        var next = work.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        assertNull(work.meshInput(first, pageSize, ARGB, original.patch()));
        var sparse = mesh(next, profile, quality, work.meshInput(next, pageSize, ARGB, original.patch()));
        assertTrue(sparse.patch().skippedPages() > 0);
        assertFalse(sparse.patch().skipsPage(0));
        int wallStart = ceilDiv(sparse.segments() * sparse.bands() * 6, pageSize);
        int fixedPages = sparse.segments() * (sparse.bands() * 6
                + RingSurfaceMesh.wallVerticesPerSegment(RingWallStyle.DEFAULT)) / pageSize;
        assertTrue(java.util.stream.IntStream.range(wallStart, fixedPages).anyMatch(sparse.patch()::skipsPage));
        assertEquals(sparse.vertexCount(), sparse.packedVertexCount() + pageSize * sparse.patch().skippedPages());
        var full = mesh(next, profile, quality, null);
        compareFull(full, pageSize, reconstruct(sparse, pageSize, old));
        assertArrayEquals(full.layerOffsets(), sparse.layerOffsets());

        // Wall vertices also depend on saved height, seed and the entire style.
        var input = work.meshInput(next, pageSize, ARGB, original.patch());
        for (int changed = 0; changed < 4; changed++) {
            var revised = RingSurfaceMesh.build(geometry, next.display(), true, 64,
                    changed == 0 ? 97 : 96, changed == 1 ? 161 : 160,
                    changed == 2 ? RingWallStyle.LEGACY : RingWallStyle.DEFAULT,
                    changed == 3 ? 8 : 7, profile, quality.usesSplitSurface(), input);
            assertEquals(0, revised.patch().skippedPages());
        }

        // A changed packed color, nonaligned page, fresh worker or different
        // grid cannot borrow geometry from the displayed mesh.
        assertEquals(0, mesh(next, profile, quality,
                work.meshInput(next, pageSize, ARGB + 1, original.patch())).patch().skippedPages());
        assertEquals(0, mesh(next, profile, quality,
                work.meshInput(next, pageSize + 6, ARGB, original.patch())).patch().skippedPages());
        var other = new RingSurfaceWork();
        var fresh = other.prepare(atlas.snapshot(), quality, atlas.columns(), atlas.rows(), null);
        assertEquals(0, mesh(fresh, profile, quality,
                other.meshInput(fresh, pageSize, ARGB, original.patch())).patch().skippedPages());
        assertEquals(0, mesh(fresh, profile, quality,
                work.meshInput(next, pageSize, ARGB, original.patch())).patch().skippedPages());
    }

    private static RingSurfaceMesh.Mesh mesh(RingSurfaceWork.Prepared frame, RingRenderProfile profile,
                                              RingLodQuality quality, RingSurfacePatch.Input input) {
        return RingSurfaceMesh.build(frame.display().geometry(), frame.display(), true, 64, 96, 160, RingWallStyle.DEFAULT, 7,
                profile, quality.usesSplitSurface(), input);
    }

    private static int[] reconstruct(RingSurfaceMesh.Mesh mesh, int page, int[] old) {
        int[] output = Arrays.copyOf(old, mesh.vertexCount() * 10);
        emit(mesh, page, output, false);
        return output;
    }

    // Stream the independent rebuild against the displayed words. This still checks every
    // raw attribute, including the short tail, without allocating a second full High mesh.
    private static void compareFull(RingSurfaceMesh.Mesh mesh, int page, int[] displayed) {
        assertEquals(mesh.vertexCount() * 10, displayed.length);
        assertEquals(mesh.vertexCount(), mesh.packedVertexCount());
        emit(mesh, page, displayed, true);
    }

    private static void emit(RingSurfaceMesh.Mesh mesh, int page, int[] output, boolean compare) {
        int[] seen = {0, 0};
        mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
            int color = -1, drop;
            float ax, ay, az;
            boolean ready;
            private void word(int index, int bits) {
                if (!compare) output[index] = bits;
                else if (bits != output[index]) assertEquals(bits, output[index], "mesh word " + index);
            }
            @Override public void underlayDrop(int blocks) { drop = blocks; }
            @Override public void intrinsic(float x, float y, float z) {
                if (ready) throw new AssertionError("extra intrinsic point");
                ax = x; ay = y; az = z; ready = true;
            }
            @Override public void sideColor(int rgb) { color = rgb; }
            @Override public void vertex(float x, float y, float z, float u, float v) {
                while (mesh.patch().skipsPage(seen[0] / page)) seen[0] += page;
                int vertex = seen[0]++;
                int segment = vertex / (mesh.bands() * 6);
                int band = vertex / 6 % mesh.bands();
                if (segment < mesh.segments() && (band == 0 || band == mesh.bands() / 2 || band == mesh.bands() - 1)) {
                    assertEquals(mesh.triangleVertex(segment, band, vertex % 6),
                            new RingSurfaceMesh.Vertex(x, y, z, u, v));
                }
                if (!ready) throw new AssertionError("missing intrinsic point");
                int i = vertex * 10;
                word(i + 6, Float.floatToRawIntBits(ax));
                word(i + 7, Float.floatToRawIntBits(ay));
                word(i + 8, Float.floatToRawIntBits(az));
                word(i + 9, drop);
                drop = 0;
                ready = false;
                word(i, Float.floatToRawIntBits(x));
                word(i + 1, Float.floatToRawIntBits(y));
                word(i + 2, Float.floatToRawIntBits(z));
                word(i + 3, Float.floatToRawIntBits(u));
                word(i + 4, Float.floatToRawIntBits(v));
                word(i + 5, color);
                seen[1]++;
            }
        });
        // The entire suffix may already be on the GPU, including a short final page.
        while (seen[0] < mesh.vertexCount() && mesh.patch().skipsPage(seen[0] / page)) {
            seen[0] = Math.min(mesh.vertexCount(), seen[0] + page);
        }
        assertEquals(mesh.vertexCount(), seen[0]);
        assertEquals(mesh.packedVertexCount(), seen[1]);
    }

    private static int ceilDiv(long n, int d) { return Math.toIntExact(-Math.floorDiv(-n, d)); }

    @Test void highUnlayeredNarrowDeckKeepsTheBaseAtTheBanksAcrossTheWrap() {
        var g = new RingGeometry(128, 2048);
        var atlas = new RingTerrainAtlas(g, 19, 1);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            atlas.putCell(x, z, z == 64 ? 121 : 63, 0x455665, 0);
        }
        var quality = RingLodQuality.HIGH;
        var profile = quality.profile(g, 10);
        var work = new RingSurfaceWork();
        var first = work.prepare(atlas.snapshot(), quality, 2048, 128, null);
        int page = 6 * 128 * 32;
        var original = mesh(first, profile, quality, work.meshInput(first, page, ARGB, null));
        int[] old = reconstruct(original, page, new int[0]);
        int observed = 0;
        for (int i = 0; i < original.segments() * original.bands() * 6 * 10; i += 10) {
            float y = Float.intBitsToFloat(old[i + 7]);
            if (y <= 79) continue;
            observed++;
            assertEquals(63, y - old[i + 9], 0.51);
        }
        assertTrue(observed > original.segments());
        atlas.putCell(0, 64, 139, 0x102030, 0);
        var next = work.prepare(atlas.snapshot(), quality, 2048, 128, null);
        var sparse = mesh(next, profile, quality, work.meshInput(next, page, ARGB, original.patch()));
        assertTrue(sparse.patch().skippedPages() > 0);
        compareFull(mesh(next, profile, quality, null), page, reconstruct(sparse, page, old));
    }

    @Test void narrowElevatedStripOverUnevenBanksUsesTheHigherBank() {
        float[] y = new float[10 * 9];
        Arrays.fill(y, 80);
        Arrays.fill(y, 50, y.length, 95);
        Arrays.fill(y, 20, 30, 123);
        Arrays.fill(y, 30, 40, 110);
        Arrays.fill(y, 40, 50, 112);
        for (int z = 2; z <= 4; z++) {
            assertEquals(95, y[z * 10] - RingSurfaceMesh.underlayDrop(y, 10, 8, 0, z));
        }
        assertEquals(0, RingSurfaceMesh.steppedDrop(123, 110, 97, 80, 95));
        assertEquals(0, RingSurfaceMesh.steppedDrop(123, 110, 112, 80, 112));
        assertEquals(0, RingSurfaceMesh.steppedDrop(123, 110, 112, 60, 95));
    }

    @Test void bilinearShouldersRequireBothBanksAndStopAtTheFiniteRim() {
        for (int step : new int[]{1, 8}) {
            var atlas = new RingTerrainAtlas(RING, 12, step);
            for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
                atlas.putCell(x, z, 77, 0x455665, 0);
            }
            int width = step == 1 ? 4 : 1;
            for (int x = 0; x < width; x++) for (int z = 0; z < atlas.rows(); z++) {
                atlas.putCell(x, z, 122, 0x455665, 0);
            }
            assertEquals(19, RingSurfaceMesh.shoulderDrop(atlas, 0, 7, 122, 96.2));
            atlas.putCell(width, 7, 122, 0x455665, 0);
            assertEquals(0, RingSurfaceMesh.shoulderDrop(atlas, 0, 7, 122, 96.2));
            for (int x = 0; x < atlas.columns(); x++) atlas.putCell(x, 0, 122, 0x455665, 0);
            assertEquals(0, RingSurfaceMesh.shoulderDrop(atlas, 0, 0, 122, 96.2));
        }
    }

    @Test void highDeckGroundNeverBorrowsTheAdjacentRoofAtTheInnerFade() {
        var atlas = new RingTerrainAtlas(RING, 12, 1);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            boolean deck = z == 65 && (x & 1) != 0;
            int y = z == 64 ? 121 : 95;
            atlas.putCell(x, z, y, 0x456736, 0, y == 121 ? 0xcccccc : 0x685538, 0,
                    deck ? 0x8219 : 0);
        }
        var quality = RingLodQuality.HIGH;
        var profile = quality.profile(RING, 10);
        var work = new RingSurfaceWork();
        var prepared = work.prepare(atlas.snapshot(), quality, 2048, 128, null);
        var mesh = mesh(prepared, profile, quality, null);
        int[] stream = reconstruct(mesh, 128 * 6 * 32, new int[0]);
        int checked = 0;
        for (int i = 0; i < mesh.segments() * mesh.bands() * 6 * 10; i += 10) {
            if (Float.intBitsToFloat(stream[i + 4]) < 194) continue;
            float y = Float.intBitsToFloat(stream[i + 7]);
            if (y < 96) continue;
            assertEquals(95, y - stream[i + 9], 0.51);
            assertNotEquals(0xcccccc, stream[i + 5]);
            checked++;
        }
        assertTrue(checked > 0);
    }
}

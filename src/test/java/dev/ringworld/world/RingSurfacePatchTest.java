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
        int wallStart = Math.ceilDiv(sparse.segments() * sparse.bands() * 6, pageSize);
        int fixedPages = sparse.segments() * (sparse.bands() * 6
                + RingSurfaceMesh.wallVerticesPerSegment(RingWallStyle.DEFAULT)) / pageSize;
        assertTrue(java.util.stream.IntStream.range(wallStart, fixedPages).anyMatch(sparse.patch()::skipsPage));
        assertEquals(sparse.vertexCount(), sparse.packedVertexCount() + pageSize * sparse.patch().skippedPages());
        var full = mesh(next, profile, quality, null);
        assertEquals(-1, Arrays.mismatch(reconstruct(full, pageSize, new int[0]),
                reconstruct(sparse, pageSize, old)));
        assertArrayEquals(full.layerOffsets(), sparse.layerOffsets());

        // Wall vertices also depend on saved height, seed and the entire style.
        var input = work.meshInput(next, pageSize, ARGB, original.patch());
        for (int changed = 0; changed < 4; changed++) {
            var revised = RingSurfaceMesh.build(geometry, next.display(), true, 64,
                    changed == 0 ? 97 : 96, changed == 1 ? 161 : 160,
                    changed == 2 ? RingWallStyle.LEGACY : RingWallStyle.DEFAULT,
                    changed == 3 ? 8 : 7, profile, quality == RingLodQuality.MEDIUM, input);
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
                profile, quality == RingLodQuality.MEDIUM, input);
    }

    private static int[] reconstruct(RingSurfaceMesh.Mesh mesh, int page, int[] old) {
        int[] output = Arrays.copyOf(old, mesh.vertexCount() * 6);
        int[] seen = {0, 0};
        mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
            int color = -1;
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
                int i = vertex * 6;
                output[i] = Float.floatToRawIntBits(x);
                output[i + 1] = Float.floatToRawIntBits(y);
                output[i + 2] = Float.floatToRawIntBits(z);
                output[i + 3] = Float.floatToRawIntBits(u);
                output[i + 4] = Float.floatToRawIntBits(v);
                output[i + 5] = color;
                seen[1]++;
            }
        });
        assertEquals(mesh.vertexCount(), seen[0]);
        assertEquals(mesh.packedVertexCount(), seen[1]);
        return output;
    }
}

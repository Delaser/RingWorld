package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfaceDiagonalTest {
    private static final RingGeometry GEOMETRY = new RingGeometry(128, 1024);
    private static final RingRenderProfile PROFILE = RingRenderProfile.create(GEOMETRY, 128, 1024, 128, 8);
    private static final int LAST = 127, BAND = 2, STONE = 0x777777;

    // The final eight-block cell has high A and C, low B and D. The high corner
    // at C straddles the wrap. Neither split can be chosen from the corners alone.
    private static RingTerrainAtlas saddle(int step, int interior) {
        var atlas = new RingTerrainAtlas(GEOMETRY, 312, step);
        for (int z = 0; z < atlas.rows(); z++) {
            for (int x = 0; x < atlas.columns(); x++) {
                int dx = (x + 8 / step + 1) % atlas.columns() - 1;
                int dz = z - 16 / step;
                int far = 8 / step;
                boolean high = (dx >= -1 && dx <= 0 && dz >= -1 && dz <= 0)
                        || (dx >= far - 1 && dx <= far && dz >= far - 1 && dz <= far);
                boolean inside = dx > 0 && dz > 0 && dx < far - 1 && dz < far - 1;
                atlas.putCell(x, z, high ? 90 : inside ? interior : 60, STONE, 0);
            }
        }
        return atlas;
    }

    private static RingSurfaceMesh.Mesh mesh(RingTerrainAtlas atlas) {
        return RingSurfaceMesh.build(GEOMETRY, atlas, true, 64, 64, 0,
                RingWallStyle.DEFAULT, 297, PROFILE, true);
    }

    private static boolean alternate(RingSurfaceMesh.Mesh mesh) {
        // ABD/BCD repeats D at 2 and 5, while ABC/ACD repeats C at 2 and 4.
        return mesh.triangleVertex(LAST, BAND, 2).x() == mesh.triangleVertex(LAST, BAND, 5).x();
    }

    @Test
    void fitFollowsInteriorAtSameCornersAndPreservesEmissionAndWrappedEdges() {
        for (int step : new int[]{1, 2}) {
            var valley = mesh(saddle(step, 60));
            var ridge = mesh(saddle(step, 90));
            assertTrue(alternate(valley));
            assertFalse(alternate(ridge));
            assertEquals(ridge.vertexCount(), valley.vertexCount());
            for (int v : new int[]{0, 1, 4, 5}) {
                var before = ridge.triangleVertex(LAST, BAND, v);
                var after = valley.triangleVertex(LAST, BAND, v);
                assertEquals(before.x(), after.x());
                assertEquals(before.y(), after.y());
                assertEquals(before.z(), after.z());
            }
            for (int v : new int[]{1, 4}) {
                var end = valley.triangleVertex(LAST, BAND, v);
                var start = valley.triangleVertex(0, BAND, v == 1 ? 0 : 5);
                assertEquals(start.x(), end.x());
                assertEquals(start.y(), end.y());
                assertEquals(start.z(), end.z());
            }
            int offset = (LAST * valley.bands() + BAND) * 6;
            int[] index = {0};
            valley.emitTriangles((x, y, z, u, v) -> {
                int local = index[0]++ - offset;
                if (local >= 0 && local < 6) {
                    assertEquals(valley.triangleVertex(LAST, BAND, local), new RingSurfaceMesh.Vertex(x, y, z, u, v));
                }
            });
            assertEquals(valley.vertexCount(), index[0]);
        }
    }

    @Test
    void protectedWaterAndLayerFootprintsDoNotChangeSplit() {
        for (int step : new int[]{1, 2}) {
            var atlas = saddle(step, 60);
            int x = atlas.columns() - 2, z = 16 / step + 1;
            atlas.putCell(x, z, 60, STONE, 0, STONE, 15);
            assertFalse(alternate(mesh(atlas)));
            atlas.putCell(x, z, 60, STONE, 0, STONE, 0, 4);
            assertFalse(alternate(mesh(atlas)));
        }
    }
}

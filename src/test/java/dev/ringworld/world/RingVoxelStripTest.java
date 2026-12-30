package dev.ringworld.world;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RingVoxelStripTest {
    private static RingTerrainAtlas flat() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 297, 1);
        for (int x = 0; x < atlas.columns(); x++)
            for (int z = 0; z < atlas.rows(); z++)
                atlas.putCell(x, z, 63, 0x7d9940);
        return atlas;
    }

    private static RingVoxelStrip strip(RingTerrainAtlas atlas, int x, int size, int previous, boolean end) {
        return new RingVoxelStrip(new RingVoxelStrip.Tile(x, size, previous, end), atlas, 4, 32);
    }

    private static List<RingSurfaceMesh.Vertex> emit(RingVoxelStrip mesh) {
        var points = new ArrayList<RingSurfaceMesh.Vertex>();
        mesh.emit((x, y, z, u, v) -> points.add(new RingSurfaceMesh.Vertex(x, y, z, u, v)));
        assertEquals(mesh.vertexCount(), points.size());
        for (var p : points) {
            assertTrue(Float.isFinite(p.x()) && Float.isFinite(p.y()));
            assertTrue(p.v() >= 0 && p.v() <= 1);
        }
        return points;
    }

    @Test void compareCurrentColumnsAndWrappedWestHaloWithoutInvalidatingOtherStrips() {
        var atlas = flat();
        var before = atlas.snapshot();
        assertTrue(atlas.sameVoxelStrip(before, 0));
        atlas.putCell(2047, 17, 74, 0x7d9940);
        assertFalse(atlas.sameVoxelStrip(before, 0));
        assertFalse(atlas.sameVoxelStrip(before, 1984));
        assertTrue(atlas.sameVoxelStrip(before, 1920));
        atlas.putCell(2047, 17, 63, 0x7d9940);
        assertTrue(atlas.sameVoxelStrip(before, 0));
        atlas.putCell(63, 1, 63, 0x7d9940, 0, 0x7d9940, 15);
        assertFalse(atlas.sameVoxelStrip(before, 0));
        assertFalse(atlas.sameVoxelStrip(before, 64));
        assertTrue(atlas.sameVoxelStrip(before, 128));
    }

    @Test void canopyFacesUseNewHeightBeforeTheFarTextureCommits() {
        var atlas = flat();
        var old = atlas.snapshot();
        var tile = new RingVoxelStrip.Tile(0, 1, 0, true);
        int[] cover = new int[(RingVoxelStrip.WIDTH + 1) * 128];
        for (int z = 30; z < 40; z++) {
            atlas.putCell(18, z, 91, 0x719150);
            cover[19 * 128 + z] = RingUltraCoverage.scan(90, -64,
                    y -> y >= 89 ? RingUltraCoverage.LEAVES : y >= 63 ? RingUltraCoverage.AIR : RingUltraCoverage.SOLID);
        }
        var stale = emit(new RingVoxelStrip(tile, old, 4, 32, cover));
        var first = emit(new RingVoxelStrip(tile, atlas, 4, 32, cover, old));
        assertNotEquals(stale, first);
        assertEquals(emit(new RingVoxelStrip(tile, atlas, 4, 32, cover)), first);
        assertEquals(63, old.cellHeight(18, 30));
        for (int z = 30; z < 40; z++) cover[19 * 128 + z] = RingUltraCoverage.scan(90, -64,
                y -> y >= 89 ? RingUltraCoverage.LEAVES : y >= 81 ? RingUltraCoverage.AIR : RingUltraCoverage.SOLID);
        assertNotEquals(first, emit(new RingVoxelStrip(tile, atlas, 4, 32, cover, old)));
    }

    @Test void flatOceanMergesAlongWidthAndKeepsWaterCoordinates() {
        var atlas = flat();
        for (int z = 0; z < 128; z++) atlas.putCell(3,z,63,0x334499,0,0x334499,15);
        var points = emit(strip(atlas, 0, 1, 0, true));
        assertEquals(RingVoxelStrip.WIDTH * 4 * 6, points.size());
        assertEquals(24, points.stream().filter(p -> p.u() < 0).count());
        assertEquals(RingVoxelStrip.WIDTH / 2 * 4 * 6, emit(strip(atlas, 128, 2, 1, false)).size());
    }

    @Test void seamAndFineToCoarseFaceHaveOneOwner() {
        var atlas = flat();
        atlas.putCell(2047, 19, 84, 0xaaff77);
        var fine = emit(strip(atlas, 2048 - RingVoxelStrip.WIDTH, 1, 1, false));
        var coarse = emit(strip(atlas, 0, 2, 1, false));
        assertEquals(6, coarse.stream().filter(v -> v.u() >= 2).count());

        assertEquals(3 * 6, fine.stream().filter(v -> v.u() >= 2).count());
        assertTrue(coarse.stream().filter(p -> p.u() >= 2).allMatch(p -> p.x() == 0 && (p.z() == -45 || p.z() == -44)));
    }

    @Test void capAndElevatedDeckLeaveTheSameRealOpening() {
        var atlas = flat();
        int cap = (1 << 9) | (2 << 5) | 6;
        atlas.putCell(33, 17, 72, 0x117711, 0, 0x337733, 0, cap);
        var crown = emit(strip(atlas, 0, 1, 1, false));
        atlas.putCell(33, 17, 63, 0x117711, 0, 0x337733, 0, cap | 0x8000);
        var deck = emit(strip(atlas, 0, 1, 1, false));
        for (var vertices : List.of(crown, deck)) {
            int walls = 0;
            for (int i = 0; i < vertices.size(); i += 6) {
                var face = vertices.subList(i, i + 6);
                double low = face.stream().mapToDouble(p -> Math.hypot(p.x(), p.y())).min().orElseThrow();
                double high = face.stream().mapToDouble(p -> Math.hypot(p.x(), p.y())).max().orElseThrow();
                if (high - low < 0.01) continue;
                assertEquals(atlas.geometry().physicalRadiusAt(72), low, 0.001);
                assertEquals(atlas.geometry().physicalRadiusAt(69), high, 0.001);
                walls++;
            }
            assertEquals(4, walls);
        }
    }

    @Test void noIncompleteOrReducedSource() {
        assertThrows(IllegalArgumentException.class, () -> strip(
                new RingTerrainAtlas(new RingGeometry(128, 2048), 1, 1), 0, 1, 0, true));
        assertThrows(IllegalArgumentException.class, () -> strip(
                new RingTerrainAtlas(new RingGeometry(128, 2048), 1, 2), 0, 1, 0, true));
    }

    @Test void legacyIndicesReuseExactlyTheSameIntrinsicCornersAcrossWrap() {
        var atlas = flat();
        atlas.putCell(2047, 64, 98, 0x7d9940);
        for (int step : new int[]{1, 2}) {
            var mesh = strip(atlas, 1984, step, 1, true);
            var positions = new ArrayList<RingSurfaceMesh.Vertex>();
            mesh.emit(new RingSurfaceMesh.VertexConsumer() {
                float blockX, blockY, blockZ;
                @Override public void intrinsic(float x, float y, float z) {
                    blockX = x;
                    blockY = y;
                    blockZ = z;
                }
                @Override public void vertex(float x, float y, float z, float u, float v) {
                    assertEquals(blockZ, z);
                    assertEquals(atlas.geometry().physicalRadiusAt(blockY), Math.hypot(x, y), 0.001);
                    positions.add(new RingSurfaceMesh.Vertex(blockX, blockY, blockZ, u, v));
                }
            });
            assertEquals(mesh.vertexCount(), positions.size());
            assertTrue(positions.stream().anyMatch(point -> point.x() == 2048));
            for (int start = 0; start < positions.size(); start += 6) {
                assertEquals(positions.get(start), positions.get(start + 3));
                assertEquals(positions.get(start + 2), positions.get(start + 4));
            }
        }
    }
}

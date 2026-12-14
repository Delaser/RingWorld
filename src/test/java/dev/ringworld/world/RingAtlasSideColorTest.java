package dev.ringworld.world;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RingAtlasSideColorTest {
    private static final RingGeometry GEOMETRY = new RingGeometry(128, 2048);

    @Test void sideMaterialSurvivesSnapshotWireAndDisk(@TempDir Path directory) throws Exception {
        var atlas = new RingTerrainAtlas(GEOMETRY, 12, 1);
        atlas.putCell(3, 4, 96, 0x22AA22, 5, 0x888888);
        var snapshot = atlas.snapshot();
        atlas.putCell(3, 4, 96, 0x22AA22, 5, 0xAA6633);
        assertEquals(0x888888, snapshot.cellSideColor(3, 4));
        var client = new RingTerrainAtlas(GEOMETRY, 12, 1);
        client.applyTile(0, 0, snapshot.encodeTile(0, 0));
        assertEquals(0x888888, client.cellSideColor(3, 4));
        Path path = directory.resolve("atlas.gz"); client.save(path);
        assertEquals(0x888888, RingTerrainAtlas.load(path, GEOMETRY, 12).cellSideColor(3, 4));
        assertEquals(0x22AA22, client.cellColor(3, 4));
        assertEquals(5, client.cellBlockLight(3, 4));
    }

    @Test void sideChangesInvalidateMeshButOrdinaryTopColourChangesDoNot() {
        var atlas = new RingTerrainAtlas(GEOMETRY, 12, 1);
        atlas.putCell(0, 0, 90, 0x228822);
        long original = atlas.surfaceHeightFingerprint();
        atlas.putCell(0, 0, 90, 0x229922);
        assertEquals(original, atlas.surfaceHeightFingerprint());
        atlas.putCell(0, 0, 90, 0x229922, 0, 0x888888);
        assertNotEquals(original, atlas.surfaceHeightFingerprint());
    }

    @Test void aLayerHashCannotMaskNewShorelineOrFullWaterCoverage() {
        var grid = new RingTerrainAtlas(GEOMETRY, 12, 2);
        // The hash for this canopy already sets the old shoreline flag.
        int color = 0x345138;
        var cache = new RingTerrainAtlas.SurfaceKeys();
        long[] keys = new long[4];
        int i = 0;
        for (int water : new int[]{0, 3, 15, 0}) {
            grid.putCell(16, 23, 85, color, 0, color, water, 0x0223);
            keys[i] = cache.resolve(grid, 5);
            assertEquals(grid.surfaceHeightFingerprint(5), keys[i++]);
        }
        assertNotEquals(keys[0], keys[1]);
        assertNotEquals(keys[1], keys[2]);
        assertEquals(keys[0], keys[3]);
    }

    @Test void changingRimsReclassifiesUnchangedPagesIncludingIrregularLastRow() {
        var grid = new RingTerrainAtlas(new RingGeometry(144, 1040), 12, 2);
        grid.putCell(519, 71, 64, 0x553322);
        grid.putCell(2, 1, 84, 0x227722);
        var cache = new RingTerrainAtlas.SurfaceKeys();
        long original = cache.resolve(grid, 1);
        assertEquals(grid.surfaceHeightFingerprint(1), original);
        long widened = cache.resolve(grid, 16);
        assertNotEquals(original, widened);
        assertEquals(grid.surfaceHeightFingerprint(16), widened);
        var old = grid.snapshot();
        grid.invalidateCell(519, 71);
        assertNotEquals(widened, cache.resolve(grid, 16));
        assertEquals(widened, cache.resolve(old, 16));
        assertEquals(original, cache.resolve(old, 1));
    }

    @Test void matchingTopAndSideColourOnEitherInnerRimRequiresMeshRefresh() {
        for (int thickness : new int[]{1, 5, 16}) {
            var atlas = new RingTerrainAtlas(GEOMETRY, 12, 1);
            for (int row : new int[]{thickness, GEOMETRY.widthBlocks() - thickness - 1}) {
                atlas.putCell(3, row, 112, 0xaa4422);
                long before = atlas.surfaceHeightFingerprint(thickness);
                atlas.putCell(3, row, 112, 0x22aa44);
                assertNotEquals(before, atlas.surfaceHeightFingerprint(thickness));
            }
        }
    }

    @Test void steepCliffEmitsSideMaterialWithoutChangingVertexCount() {
        var atlas = new RingTerrainAtlas(GEOMETRY, 12, 1);
        for (int row=0; row<atlas.rows(); row++) for (int col=0; col<atlas.columns(); col++)
            atlas.putCell(col,row,col<1024?64:96,0x228822,0,0x888888);
        var mesh = RingSurfaceMesh.build(GEOMETRY,atlas,true,64,64,1,
                RingLodQuality.HIGH.profile(GEOMETRY,96));
        int[] counts = new int[2];
        mesh.emitTriangles(new RingSurfaceMesh.VertexConsumer() {
            int material = -1;
            @Override public void sideColor(int rgb) { material=rgb; }
            @Override public void vertex(float x,float y,float z,float u,float v) {
                counts[0]++;
                if(u>=2) { assertEquals(0x888888,material); counts[1]++; }
                else assertEquals(-1,material);
            }
        });
        assertEquals(mesh.vertexCount(),counts[0]);
        assertTrue(counts[1]>0);
    }
}

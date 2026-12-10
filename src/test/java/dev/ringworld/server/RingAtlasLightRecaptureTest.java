package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasLightRecaptureTest {
    @Test
    void publishedLightChangesKeepTheSurfaceAndAllPackedFields() {
        var atlas = new RingTerrainAtlas(new RingGeometry(320, 1024), 123, 1);
        atlas.putCell(3, 0, 60, 42, 0, 11, 4, 0xabcd);
        long initial = atlas.contentFingerprint();
        assertTrue(atlas.updateCellLight(3, 0, 14));
        assertEquals(14, atlas.cellBlockLight(3, 0));
        assertNotEquals(initial, atlas.contentFingerprint());
        assertEquals(60, atlas.cellHeight(3, 0));
        assertEquals(42, atlas.cellColor(3, 0));
        assertEquals(11, atlas.cellSideColor(3, 0));
        assertEquals(4, atlas.cellWaterCoverage(3, 0));
        assertEquals(0xabcd, atlas.cellLayer(3, 0));
        assertFalse(atlas.updateCellLight(3, 0, 14));
        assertTrue(atlas.updateCellLight(3, 0, 0));
        assertEquals(initial, atlas.contentFingerprint());
    }

    @Test
    void publishedLightCannotAcknowledgeMissingSurfaceData() {
        var atlas = new RingTerrainAtlas(new RingGeometry(320, 1024), 123, 1);
        assertFalse(atlas.updateCellLight(1, 0, 15));
        assertFalse(atlas.hasCell(1, 0));
    }
}

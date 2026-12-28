package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import java.util.HashSet;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ShipCollisionTerrainTest {
    private final RingGeometry ring = new RingGeometry(128, 2048);

    @Test void onlyAdjacentPhysicsCellsAndNoShipyardOrOffBandImages() {
        var cells = new HashSet<Long>();
        ShipCollisionTerrain.collect(cells, ring, 80, 0, 81, 1);
        ShipCollisionTerrain.collect(cells, ring, -28669952, 12290047, -28669950, 12290048);
        ShipCollisionTerrain.collect(cells, ring, 0, 150, 2, 152);
        assertTrue(cells.isEmpty());
        ShipCollisionTerrain.collect(cells, ring, 0, 0, 1, 1);
        assertEquals(10, cells.size());
        for (int x = -2; x < 0; x++) for (int z = -2; z <= 2; z++)
            assertTrue(cells.contains(ChunkPos.asLong(x, z)));
        ShipCollisionTerrain.collect(cells, ring, 2046, 62, 2047, 63);
        assertTrue(cells.contains(ChunkPos.asLong(128, 3)));
        assertFalse(cells.contains(ChunkPos.asLong(128, 4)));
    }

    @Test void markedCornerIncludesBothAxesAndSharedCellsOnlyOnce() {
        var cells = new HashSet<Long>();
        for (int i = 0; i < 2; i++)
            ShipCollisionTerrain.collect(cells, ring.netherTorus(), 2046, 1022, 2047, 1023);
        assertEquals(16, cells.size());
        assertTrue(cells.contains(ChunkPos.asLong(128, 64)));
        assertTrue(cells.contains(ChunkPos.asLong(127, 64)));
        assertTrue(cells.contains(ChunkPos.asLong(128, 63)));
        assertFalse(cells.contains(ChunkPos.asLong(127, 63)));
    }
}

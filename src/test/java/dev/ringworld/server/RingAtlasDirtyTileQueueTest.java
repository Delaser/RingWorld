package dev.ringworld.server;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingAtlasDirtyTileQueueTest {
    @Test
    void finalDirtyTileRemainsPublishedUntilAdapterDrainsIt() {
        RingAtlasDirtyTileQueue queue = new RingAtlasDirtyTileQueue();
        RingAtlasPregenerationService.TileCoordinate finalTile =
                new RingAtlasPregenerationService.TileCoordinate(3, 1);

        queue.publish(finalTile);
        assertTrue(queue.hasPending());
        assertEquals(Set.of(finalTile), queue.drain());
        assertFalse(queue.hasPending());
    }

    @Test
    void capturesCoalesceWithinTilesAndRepublishAfterEachDrain() {
        var queue = new RingAtlasDirtyTileQueue();
        var a = new RingAtlasPregenerationService.TileCoordinate(1, 2);
        var b = new RingAtlasPregenerationService.TileCoordinate(1, 3);
        for (int row = 32; row < 64; row++) {
            for (int col = 16; col < 32; col++) queue.publishCell(col, row);
        }
        var published = queue.drain();
        assertEquals(Set.of(a, b), published);
        assertFalse(queue.hasPending());
        queue.publishCell(31, 63);
        assertTrue(queue.hasPending());
        assertEquals(Set.of(b), queue.drain());
        assertEquals(Set.of(a, b), published);
    }
}

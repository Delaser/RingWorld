package dev.ringworld.server;

import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasClientStreamTest {
    @Test
    void denseOrderCoversEveryTileEvenWithShortFinalBandsAndAtBothWalls() {
        for (int columns : new int[]{1, 2, 7, 63, 64, 65, 128, 145, 2_048}) {
            for (int rows : new int[]{1, 2, 7, 8, 16, 32}) {
                for (int z : new int[]{0, rows / 2, rows - 1}) {
                    var order = new RingAtlasTileOrder(columns, rows, 64, columns - 1, z);
                    var visited = new java.util.BitSet();
                    int total = columns * rows;
                    for (int i = 0; i < total; i++) {
                        int tile = order.index(i);
                        assertTrue(tile >= 0 && tile < total);
                        visited.set(tile);
                    }
                    assertEquals(total, visited.cardinality());
                    assertEquals(-1, order.index(total));
                }
            }
        }
    }

    @Test
    void playerAtTheWrapGetsBothSidesAndInterleavedEditsWithoutLosingAnInitialTile() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2_048), 5L, 2);
        for (int z = 0; z < atlas.rows(); z++) {
            for (int x = 0; x < atlas.columns(); x++) atlas.putCell(x, z, 63, 1);
        }
        var order = RingAtlasTileOrder.around(atlas, 2_048.5, 0.0);
        assertEquals(order, RingAtlasTileOrder.around(atlas, 0.5, 0.0));
        assertEquals(63, RingAtlasTileOrder.around(atlas, -0.5, 0.0).centreX());
        var stream = new RingTerrainAtlasServer.ClientStream(null, atlas, -1, order);
        var first = new TileCoordinate(0, 2);
        var across = new TileCoordinate(63, 2);
        assertEquals(first, stream.nextTile());
        stream.queueChange(across);
        stream.queueChange(first);
        assertEquals(first, stream.nextTile());
        assertEquals(across, stream.nextTile());
        int count = 2;
        while (stream.hasTiles()) {
            stream.nextTile();
            count++;
        }
        assertEquals(256, count);
        assertFalse(new RingTerrainAtlasServer.ClientStream(null, atlas, 0, order).hasTiles());
    }

    @Test
    void overviewRequiresACompleteServerAndALongColdStream() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2_048), 5L);
        for (int z = 0; z < atlas.rows(); z++) {
            for (int x = 0; x < atlas.columns(); x++) {
                if (x != 0 || z != 0) atlas.putCell(x, z, 63, 1);
            }
        }
        assertFalse(new RingTerrainAtlasServer.ClientStream(null, atlas, -1).awaitingOverview());
        atlas.putCell(0, 0, 63, 1);
        var cold = new RingTerrainAtlasServer.ClientStream(null, atlas, -1);
        assertTrue(cold.awaitingOverview());
        assertFalse(new RingTerrainAtlasServer.ClientStream(null, atlas, 0).awaitingOverview());
        int count = 0;
        while (cold.hasTiles()) {
            cold.nextTile();
            count++;
        }
        assertEquals(atlas.tileColumns() * atlas.tileRows(), count);
        var shortStream = new RingTerrainAtlas(atlas.geometry(), 5L, 4);
        for (int z = 0; z < shortStream.rows(); z++) {
            for (int x = 0; x < shortStream.columns(); x++) shortStream.putCell(x, z, 63, 1);
        }
        assertFalse(new RingTerrainAtlasServer.ClientStream(null, shortStream, -1).awaitingOverview());
    }

    @Test
    void initialTransferIncludesUnsentChangesAndReplaysSentChangesOnce() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 17);
        for (int x = 0; x < 4; x++) atlas.putCell(x * 16, 0, 70, 1);
        var stream = new RingTerrainAtlasServer.ClientStream(null, atlas, -1);
        var first = new TileCoordinate(0, 0);
        var pending = new TileCoordinate(3, 0);
        assertEquals(first, stream.nextTile());
        stream.queueChange(pending);
        stream.queueChange(first);
        stream.queueChange(first);
        var newlyCaptured = new TileCoordinate(8, 1);
        stream.queueChange(newlyCaptured);
        assertEquals(first, stream.nextTile());
        assertEquals(new TileCoordinate(1, 0), stream.nextTile());
        assertEquals(newlyCaptured, stream.nextTile());
        assertEquals(new TileCoordinate(2, 0), stream.nextTile());
        assertEquals(pending, stream.nextTile());
        assertFalse(stream.hasTiles());
    }

    @Test
    void completeCacheStreamsOnlyChangedTiles() {
        var stream = new RingTerrainAtlasServer.ClientStream(null, new RingTerrainAtlas(new RingGeometry(512, 32768), 17), 0);
        assertFalse(stream.hasTiles());
        var last = new TileCoordinate(2047, 31);
        stream.queueChange(last);
        assertTrue(stream.hasTiles());
        assertEquals(last, stream.nextTile());
        assertFalse(stream.hasTiles());
    }
}

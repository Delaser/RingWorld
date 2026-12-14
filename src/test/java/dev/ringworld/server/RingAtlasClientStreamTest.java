package dev.ringworld.server;

import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasClientStreamTest {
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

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
    void overviewSharesOneSnapshotWithoutDelayingOrReplacingTiles() throws Exception {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 29L, 1);
        for (int row = 0; row < atlas.rows(); row++) {
            for (int col = 0; col < atlas.columns(); col++) atlas.putCell(col, row, 65, 0x448833);
        }
        java.util.ArrayDeque<Runnable> tasks = new java.util.ArrayDeque<>();
        var job = new RingTerrainAtlasServer.Overview(atlas, tasks::add);
        var first = new RingTerrainAtlasServer.ClientStream(null, atlas, -1);
        var peer = new RingTerrainAtlasServer.ClientStream(null, atlas, -1);
        first.attachOverview(job);
        peer.attachOverview(job);
        assertNull(first.takeOverview(atlas));
        assertEquals(new TileCoordinate(0, 0), first.nextTile());
        assertTrue(job.reusable(atlas));
        assertEquals(1, tasks.size());
        tasks.remove().run();
        byte[] bytes = first.takeOverview(atlas);
        assertNotNull(bytes);
        assertSame(bytes, peer.takeOverview(atlas));
        assertNull(first.takeOverview(atlas));
        assertEquals(29L, dev.ringworld.world.RingTerrainPreview.decode(bytes).worldHash());
        assertTrue(job.reusable(atlas));
        atlas.putCell(0, 0, 80, 0x998877, 12);
        assertFalse(job.reusable(atlas));
        var cancelled = new RingTerrainAtlasServer.Overview(atlas, tasks::add);
        first.attachOverview(cancelled);
        cancelled.cancel();
        tasks.remove().run();
        assertNull(first.takeOverview(atlas));
        assertFalse(cancelled.reusable(atlas));
        peer.attachOverview(job);
        while (peer.hasTiles()) peer.nextTile();
        assertNull(peer.takeOverview(atlas));

        // A live edit while a shared job runs must reach the client via the tile queue.
        var running = new RingTerrainAtlasServer.Overview(atlas, tasks::add);
        var cold = new RingTerrainAtlasServer.ClientStream(null, atlas, -1);
        cold.attachOverview(running);
        TileCoordinate sent = cold.nextTile();
        atlas.putCell(0, 0, 91, 0x997744, 3);
        cold.queueChange(sent);
        assertTrue(running.reusable(atlas));
        tasks.remove().run();
        assertNotNull(cold.takeOverview(atlas));
        assertEquals(sent, cold.nextTile());
        assertFalse(running.reusable(atlas));

        var warm = new RingTerrainAtlasServer.ClientStream(null, atlas, 0);
        warm.attachOverview(job);
        assertNull(warm.takeOverview(atlas));
        var replaced = new RingTerrainAtlasServer.ClientStream(null, atlas, -1);
        replaced.attachOverview(job);
        assertNull(replaced.takeOverview(new RingTerrainAtlas(atlas.geometry(), 30L)));
        assertNull(replaced.takeOverview(atlas));
    }

    @Test
    void sameTickMulticastReusesBytesWithoutMissingAnEditBeforeRevisionAdvance() throws Exception {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 1024), 73, 1);
        var first = new TileCoordinate(0, 0);
        atlas.putCell(0, 0, 64, 0x445566, 2);
        var batch = new RingTerrainAtlasServer.TileBatch(atlas);
        byte[] before = batch.data(first);
        assertSame(before, batch.data(new TileCoordinate(0, 0)));
        assertNotSame(before, new RingTerrainAtlasServer.TileBatch(atlas).data(first));
        long revision = atlas.revision();
        atlas.putCell(0, 0, 80, 0x998877, 12);
        assertEquals(revision, atlas.revision());
        byte[] after = batch.data(first);
        assertNotSame(before, after);
        assertArrayEquals(atlas.encodeTile(0, 0), after);
        assertSame(after, batch.data(first));
        var client = new RingTerrainAtlas(atlas.geometry(), 73, 1);
        client.applyTile(0, 0, before);
        assertEquals(64, client.cellHeight(0, 0));
        client.applyTile(0, 0, after);
        assertEquals(atlas.contentFingerprint(), client.contentFingerprint());
    }

    @Test
    void divergentStreamsStayBoundedWithoutDroppingOverflowTiles() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 1024), 73, 1);
        var batch = new RingTerrainAtlasServer.TileBatch(atlas);
        byte[] first = batch.data(new TileCoordinate(0, 0));
        for (int x = 1; x < atlas.tileColumns(); x++) {
            var tile = new TileCoordinate(x, 0);
            byte[] data = batch.data(tile);
            assertArrayEquals(atlas.encodeTile(x, 0), data);
            if (x >= 16) assertNotSame(data, batch.data(tile));
        }
        assertSame(first, batch.data(new TileCoordinate(0, 0)));
    }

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

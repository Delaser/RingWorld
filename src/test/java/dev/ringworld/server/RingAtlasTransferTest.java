package dev.ringworld.server;

import dev.ringworld.net.RingAtlasBatchPayload;
import dev.ringworld.net.RingAtlasBatchReceipt;
import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.server.RingTerrainAtlasServer.ClientStream;
import dev.ringworld.world.RingAtlasBatch;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

import static dev.ringworld.server.RingAtlasTransfer.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class RingAtlasTransferTest {
    private static RingTerrainAtlas atlas() {
        var grid = new RingTerrainAtlas(new RingGeometry(128, 2048), 42, 1);
        for (int z = 0; z < grid.rows(); z++) {
            for (int x = 0; x < grid.columns(); x++) {
                grid.putCell(x, z, z - 64, 0x234567 + x, z & 15, 0x123456 + z, x & 15, (x * 313 + z) & 65535);
            }
        }
        return grid;
    }

    private static RingAtlasBatchReceipt receipt(RingAtlasBatchPayload p) {
        return new RingAtlasBatchReceipt(p.worldHash(), p.stream(), p.sequence(), true);
    }

    @Test void capturePinsEachRowUntilEncodedAndShortBatchCannotRetainOldData() throws IOException {
        var source = atlas();
        var copy = new RingTerrainAtlas(source.geometry(), source.worldHash(), 1);
        var before = source.encodeTile(63, 0);
        var first = new RingAtlasBatch.Writer();
        first.add(source, 63, 0);
        source.putCell(1023, 15, 127, 0x876543);
        first.add(source, 64, 0);
        first.add(source, 62, 0);
        byte[] adjacent = source.encodeTile(62, 0);
        source.putCell(1007, 15, 99, 0xabcdef);
        var next = new RingAtlasBatch.Writer();
        next.add(source, 63, 0);
        var current = source.encodeTile(63, 0);
        source.putCell(1023, 15, 123, 0x123456);
        source.putCell(1024, 0, 123, 0x123456);
        byte[] oldPayload = first.compress();
        byte[] shortPayload = next.compress();
        assertArrayEquals(oldPayload, first.compress());
        RingAtlasBatch.apply(copy, oldPayload);
        assertArrayEquals(before, copy.encodeTile(63, 0));
        assertEquals(-64, copy.cellHeight(1024, 0));
        assertArrayEquals(adjacent, copy.encodeTile(62, 0));
        RingAtlasBatch.apply(copy, shortPayload);
        assertArrayEquals(current, copy.encodeTile(63, 0));
        assertEquals(768, copy.presentCount());
    }

    @Test void activeTransferResumesAfterAShortPauseAndMakesOrdinaryProgressAfterALongPause() {
        var grid = atlas();
        for (boolean recover : new boolean[]{true, false}) {
            var stream = new ClientStream(null, grid, -1);
            var tx = new RingAtlasTransfer(grid.worldHash());
            var sent = new ArrayList<RingAtlasBatchPayload>();
            tx.tick(grid, stream, sent::add, 4, Runnable::run);
            tx.tick(grid, stream, sent::add, 4, Runnable::run);
            tx.receipt(receipt(sent.remove(0)));
            int pause = recover ? 240 : RingAtlasTransfer.ACTIVE_STALL_TICKS;
            for (int i = 0; i < pause; i++) {
                assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
                assertTrue(sent.size() <= RingAtlasTransfer.WINDOW);
            }
            if (!recover) {
                int ordinary = 0;
                while (tx.tick(grid, stream, p -> fail(), 4, Runnable::run) == ORDINARY) {
                    assertTrue(stream.hasTiles());
                    for (int n = 0; n < 8 && stream.hasTiles(); n++) {
                        var tile = stream.nextTile();
                        assertTrue(tile.z() != 0 || tile.x() >= RingAtlasBatch.CAPACITY);
                        ordinary++;
                    }
                }
                while (stream.hasTiles()) {
                    stream.nextTile();
                    ordinary++;
                }
                assertEquals(FINISHED, tx.tick(grid, stream, p -> fail(), 4, Runnable::run));
                assertEquals(grid.tileColumns() * grid.tileRows() - RingAtlasBatch.CAPACITY, ordinary);
                continue;
            }
            var state = BUSY;
            for (int t = 0; t < 50 && state == BUSY; t++) {
                sent.forEach(p -> tx.receipt(receipt(p)));
                sent.clear();
                state = tx.tick(grid, stream, sent::add, 4, Runnable::run);
            }
            assertEquals(FINISHED, state);
        }
    }

    @Test void delayedReceiptsResumeOnlyAfterAllUncertainBatchesAndKeepNewerEdits() throws IOException {
        var grid = atlas();
        var copy = new RingTerrainAtlas(grid.geometry(), grid.worldHash(), 1);
        var stream = new ClientStream(null, grid, -1);
        var tx = new RingAtlasTransfer(grid.worldHash());
        var sent = new ArrayList<RingAtlasBatchPayload>();
        var delayed = new ArrayList<Runnable>();
        for (int i = 0; i < 3; i++) tx.tick(grid, stream, sent::add, 1, Runnable::run);
        tx.tick(grid, stream, sent::add, 1, delayed::add);
        assertEquals(3, sent.size());
        for (var payload : sent) RingAtlasBatch.apply(copy, payload.data());
        tx.receipt(receipt(sent.get(0)));
        // An acknowledged tile, an in-flight tile and a tile still being compressed.
        for (int z : new int[]{0, 1, 2}) {
            grid.putCell(0, z * 16, 170 + z, 32);
            stream.queueChange(new TileCoordinate(0, z));
        }
        try {
            for (int i = 0; i < RingAtlasTransfer.ACTIVE_STALL_TICKS; i++) {
                assertEquals(BUSY, tx.tick(grid, stream, p -> fail(), 4, delayed::add));
            }
            assertEquals(ORDINARY, tx.tick(grid, stream, p -> fail(), 4, Runnable::run));
            for (int i = 0; i < 8; i++) applyNext(stream, grid, copy);
            tx.receipt(receipt(sent.get(sent.size() - 1))); // Future acknowledgement.
            var second = sent.get(1);
            tx.receipt(new RingAtlasBatchReceipt(43, second.stream(), second.sequence(), true));
            tx.receipt(receipt(sent.get(0)));
            tx.receipt(receipt(second));
            assertEquals(ORDINARY, tx.tick(grid, stream, p -> fail(), 4, Runnable::run));
            tx.receipt(receipt(sent.get(sent.size() - 1)));
        } finally {
            delayed.forEach(Runnable::run);
        }
        sent.clear();
        int expectedSequence = 3;
        for (int tick = 0; tick < 100; tick++) {
            var state = tx.tick(grid, stream, sent::add, 4, Runnable::run);
            if (state == FINISHED) break;
            assertEquals(BUSY, state);
            for (var payload : sent) {
                assertEquals(expectedSequence++, payload.sequence());
                RingAtlasBatch.apply(copy, payload.data());
                tx.receipt(receipt(payload));
            }
            sent.clear();
        }
        assertTrue(expectedSequence > 3);
        assertEquals(FINISHED, tx.tick(grid, stream, p -> fail(), 4, Runnable::run));
        while (stream.hasTiles()) applyNext(stream, grid, copy);
        assertTrue(copy.isComplete());
        assertEquals(grid.contentFingerprint(), copy.contentFingerprint());
    }

    private static void applyNext(ClientStream stream, RingTerrainAtlas grid, RingTerrainAtlas copy) throws IOException {
        var tile = stream.nextTile();
        copy.applyTile(tile.x(), tile.z(), grid.encodeTile(tile.x(), tile.z()));
    }

    @Test void explicitRejectionDuringRecoveryStillRequiresFullReplay() {
        var grid = atlas();
        var stream = new ClientStream(null, grid, -1);
        var tx = new RingAtlasTransfer(grid.worldHash());
        var sent = new ArrayList<RingAtlasBatchPayload>();
        tx.tick(grid, stream, sent::add, 2, Runnable::run);
        tx.tick(grid, stream, sent::add, 2, Runnable::run);
        tx.receipt(receipt(sent.get(0)));
        for (int i = 0; i < RingAtlasTransfer.ACTIVE_STALL_TICKS; i++) {
            assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
        }
        assertEquals(ORDINARY, tx.tick(grid, stream, p -> fail(), 4, Runnable::run));
        tx.receipt(new RingAtlasBatchReceipt(42, sent.get(1).stream(), 1, false));
        assertEquals(FALLBACK, tx.tick(grid, stream, p -> fail(), 4, Runnable::run));
    }

    @Test void transpositionPreservesEveryByteAcrossTheSeamAndHandlesShortBatches() throws IOException {
        var source = atlas();
        var copy = new RingTerrainAtlas(source.geometry(), source.worldHash(), 1);
        var order = RingAtlasTileOrder.around(source, -0.5, 0.5);
        for (int i = 0; i < source.tileColumns() * source.tileRows();) {
            var w = new RingAtlasBatch.Writer();
            int capacity = i == 0 ? 1 : RingAtlasBatch.CAPACITY;
            while (w.size() < capacity && order.index(i) >= 0) {
                int k = order.index(i++);
                w.add(source, k % source.tileColumns(), k / source.tileColumns());
            }
            byte[] data = w.compress();
            assertTrue(RingAtlasBatch.apply(copy, data));
            assertFalse(RingAtlasBatch.apply(copy, data));
        }
        assertTrue(copy.isComplete());
        assertEquals(source.contentFingerprint(), copy.contentFingerprint());
        for (int z = 0; z < source.tileRows(); z++) for (int x = 0; x < source.tileColumns(); x++) {
            assertArrayEquals(source.encodeTile(x, z), copy.encodeTile(x, z));
        }
    }

    @Test void rejectCorruptionDuplicateMissingCellAndWrongLayoutBeforeFirstWrite() {
        var source = atlas();
        var copy = new RingTerrainAtlas(source.geometry(), source.worldHash(), 1);
        var w = new RingAtlasBatch.Writer();
        w.add(source, 0, 0);
        byte[] valid = w.compress();
        w.add(source, 0, 0);
        var truncated = Arrays.copyOf(valid, valid.length - 1);
        var extra = Arrays.copyOf(valid, valid.length + 1);
        var bad = valid.clone();
        bad[bad.length - 1] ^= 1;
        var incomplete = new RingAtlasBatch.Writer();
        incomplete.add(source, 0, 0);
        incomplete.add(copy, 1, 0);
        var other = new RingAtlasBatch.Writer();
        other.add(source, 0, 0);
        other.add(source, source.tileColumns() - 1, source.tileRows() - 1);
        var small = new RingTerrainAtlas(new RingGeometry(128, 1024), source.worldHash(), 1);
        assertThrows(IOException.class, () -> RingAtlasBatch.apply(small, other.compress()));
        assertEquals(0, small.presentCount());
        for (byte[] p : List.of(truncated, extra, bad, w.compress(), incomplete.compress(),
                new byte[0], new byte[RingAtlasBatch.MAX_BYTES + 1])) {
            assertThrows(IOException.class, () -> RingAtlasBatch.apply(copy, p));
            assertEquals(0, copy.presentCount());
        }
    }

    @Test void slowReaderBoundsOutstandingBatchesAndCannotCommitBeforeReceipt() {
        var grid = atlas();
        var stream = new ClientStream(null, grid, -1);
        var tx = new RingAtlasTransfer(grid.worldHash());
        var sent = new ArrayList<RingAtlasBatchPayload>();
        for (int i = 0; i < 30; i++) assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
        int pending = sent.size();
        assertTrue(pending > 1 && pending <= RingAtlasTransfer.WINDOW);
        assertTrue(sent.stream().mapToInt(p -> p.data().length).sum() <= RingAtlasTransfer.FLIGHT_BYTES);
        var first = sent.get(0);
        tx.receipt(receipt(sent.get(1)));
        tx.receipt(new RingAtlasBatchReceipt(43, first.stream(), 0, true));
        tx.receipt(new RingAtlasBatchReceipt(42, first.stream() + 1, 0, true));
        assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
        assertEquals(pending, sent.size());
        for (int i = 0; i < 200 && stream.hasInitial(); i++) {
            for (var p : List.copyOf(sent)) tx.receipt(receipt(p));
            assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
        }
        assertFalse(stream.hasInitial());
        while (sent.size() < grid.tileColumns() * grid.tileRows() / RingAtlasBatch.CAPACITY) {
            assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
        }
        for (var p : sent) if (p != sent.get(sent.size() - 1)) tx.receipt(receipt(p));
        assertEquals(BUSY, tx.tick(grid, stream, sent::add, 4, Runnable::run));
        tx.receipt(receipt(sent.get(sent.size() - 1)));
        assertEquals(FINISHED, tx.tick(grid, stream, sent::add, 4, Runnable::run));
    }

    @Test void delayedFirstJobCannotOverwriteEditAndLaterTilesReadCurrentState() throws IOException {
        var grid = atlas();
        var copy = new RingTerrainAtlas(grid.geometry(), grid.worldHash(), 1);
        var stream = new ClientStream(null, grid, -1);
        var tx = new RingAtlasTransfer(grid.worldHash());
        var sent = new ArrayList<RingAtlasBatchPayload>();
        var tasks = new ArrayList<Runnable>();
        tx.tick(grid, stream, sent::add, 1, tasks::add);
        grid.putCell(0, 0, 181, 1);
        grid.putCell(2047, 127, 170, 2);
        stream.queueChange(new TileCoordinate(0, 0));
        stream.queueChange(new TileCoordinate(127, 7));
        tx.tick(grid, stream, sent::add, 1, tasks::add);
        tasks.get(tasks.size() - 1).run();
        tx.tick(grid, stream, sent::add, 1, Runnable::run);
        assertTrue(sent.isEmpty());
        tasks.get(0).run();
        for (int tick = 0; tick < 100; tick++) {
            var state = tx.tick(grid, stream, sent::add, 4, Runnable::run);
            if (state == FINISHED) break;
            assertEquals(BUSY, state);
            for (var p : sent) {
                RingAtlasBatch.apply(copy, p.data());
                tx.receipt(receipt(p));
            }
            sent.clear();
        }
        assertFalse(stream.hasTiles());
        assertEquals(grid.contentFingerprint(), copy.contentFingerprint());
        assertEquals(181, copy.cellHeight(0, 0));
        assertEquals(170, copy.cellHeight(2047, 127));
    }

    @Test void lostOrRejectedBatchesAndUnavailableWorkersFallBack() {
        var grid = atlas();
        for (boolean reject : new boolean[]{true, false}) {
            var stream = new ClientStream(null, grid, -1);
            var tx = new RingAtlasTransfer(grid.worldHash());
            var sent = new ArrayList<RingAtlasBatchPayload>();
            tx.tick(grid, stream, sent::add, 1, Runnable::run);
            tx.tick(grid, stream, sent::add, 1, Runnable::run);
            if (reject) {
                var p = sent.get(0);
                tx.receipt(new RingAtlasBatchReceipt(42, p.stream(), 0, false));
            } else {
                for (int i = 2; i < RingAtlasTransfer.STALL_TICKS; i++) tx.tick(grid, stream, sent::add, 1, Runnable::run);
            }
            assertEquals(FALLBACK, tx.tick(grid, stream, sent::add, 1, Runnable::run));
        }
        var tx = new RingAtlasTransfer(42);
        assertEquals(FALLBACK, tx.tick(grid, new ClientStream(null, grid, -1), p -> fail(), 1,
                r -> { throw new RejectedExecutionException(); }));
    }

    @Test void ownerCanResumeOnlyItsPinnedRevisionWithEveryInterveningChange() {
        var grid = atlas();
        var copy = grid.snapshot();
        var pending = new RingTerrainAtlasServer.LocalHandoff(null, null, grid, 15);
        long revision = copy.revision(), content = copy.contentFingerprint();
        assertFalse(pending.matches(null, grid, revision, content, 16, false));
        for (int col : new int[]{1, 15, 2047}) {
            grid.putCell(col, 1, 87, 0xabcdef);
            grid.advanceRevision();
            pending.stream.queueChange(new TileCoordinate(col / 16, 0));
        }
        assertFalse(pending.matches(null, grid, revision + 1, content, 16, false));
        assertFalse(pending.matches(null, grid, revision, content ^ 1, 16, false));
        assertFalse(pending.matches(null, grid.snapshot(), revision, content, 16, false));
        assertFalse(pending.matches(null, grid, revision, content, 115, false));
        assertTrue(pending.matches(null, grid, revision, content, 114, false));
        assertFalse(pending.stream.hasInitial());
        assertEquals(new TileCoordinate(0, 0), pending.stream.nextTile());
        assertEquals(new TileCoordinate(127, 0), pending.stream.nextTile());
        assertFalse(pending.stream.hasTiles());
        assertNotEquals(content, grid.contentFingerprint());
        assertEquals(content, copy.contentFingerprint());
    }

    @Test void pendingOwnerIsSingleUseAndClearedOnTimeoutMetadataResetDisconnectOrUnload() {
        var pending = new RingTerrainAtlasServer.LocalHandoffs();
        var id = new java.util.UUID(1, 2);
        var grid = atlas();
        var first = new RingTerrainAtlasServer.LocalHandoff(null, null, grid, 10);
        var second = new RingTerrainAtlasServer.LocalHandoff(null, null, grid, 15);
        pending.put(id, first);
        pending.put(id, second);
        var edit = new TileCoordinate(7, 0);
        pending.publish(null, 110, java.util.Set.of(edit));
        assertFalse(first.stream.hasTiles());
        assertEquals(edit, second.stream.nextTile());
        assertSame(second, pending.remove(id));
        assertNull(pending.remove(id));
        pending.put(id, first);
        pending.publish(null, 110, java.util.Set.of());
        assertNull(pending.remove(id));
        pending.put(id, second);
        pending.unload(null);
        assertNull(pending.remove(id));
    }

    @Test void ownerRejectsUntrackedContentAndAbandonsOverflowForFullRepair() {
        var grid = atlas();
        var held = new RingTerrainAtlasServer.LocalHandoff(null, null, grid, 0);
        long revision = grid.revision(), fingerprint = grid.contentFingerprint();
        grid.advanceRevision();
        assertTrue(held.matches(null, grid, revision, fingerprint, 1, false));
        grid.putCell(1, 1, 85, 0xabcdef);
        grid.advanceRevision();
        assertFalse(held.matches(null, grid, revision, fingerprint, 2, false));
        assertTrue(held.matches(null, grid, revision, fingerprint, 2, true));
        var pending = new RingTerrainAtlasServer.LocalHandoffs();
        var id = new java.util.UUID(2, 1);
        pending.put(id, held);
        for (int x = 0; x < RingTerrainAtlasServer.LocalHandoffs.MAX_TILES; x++)
            pending.publish(null, 3, java.util.Set.of(new TileCoordinate(x, 0)));
        assertSame(held, pending.remove(id));
        pending.put(id, held);
        pending.publish(null, 4, java.util.Set.of(new TileCoordinate(0, 1)));
        assertNull(pending.remove(id));
    }
}

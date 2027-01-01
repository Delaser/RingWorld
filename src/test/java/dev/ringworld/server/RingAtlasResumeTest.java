package dev.ringworld.server;

import dev.ringworld.net.RingAtlasBatchReceipt;
import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingAtlasBatch;
import dev.ringworld.world.RingAtlasCacheWriter;
import dev.ringworld.world.RingAtlasResume;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasResumeTest {
    private static RingTerrainAtlas blank() {
        return new RingTerrainAtlas(new RingGeometry(128, 2048), 42L, 1);
    }

    private static RingTerrainAtlas full() {
        return fill(blank());
    }

    private static RingTerrainAtlas fill(RingTerrainAtlas source) {
        for (int z = 0; z < source.rows(); z++) for (int x = 0; x < source.columns(); x++) {
            source.putCell(x, z, z + 64, x, 12, z, 3, 0x1357);
        }
        return source;
    }

    private static RingTerrainAtlas partial(RingTerrainAtlas source) throws IOException {
        var client = new RingTerrainAtlas(source.geometry(), source.worldHash(), source.sampleStep());
        for (int z = 0; z < source.tileRows(); z++) for (int x = 0; x < source.tileColumns(); x++) {
            if (x >= 32 && x < 96) continue;
            client.applyTile(x, z, source.encodeTile(x, z));
        }
        return client;
    }

    @Test void staleFullCachesArePrivateOffersAcrossRollbackForkAndExpiredHistory(@TempDir Path temp) throws Exception {
        var file = temp.resolve("old.rwat.gz");
        var disk = full();
        disk.commitRevision(51);
        disk.save(file);
        var original = Files.readAllBytes(file);
        var live = full();
        live.putCell(2047, 0, 149, 7);
        for (long target : new long[]{20, 51, 52 + RingTerrainAtlas.MAX_REPAIR_REVISIONS}) {
            var candidate = RingTerrainAtlas.loadDownloadCandidate(file, live.geometry(), 42, target,
                    1, live.contentFingerprint()).orElseThrow();
            assertFalse(candidate.isComplete());
            assertEquals(0, candidate.revision());
            assertFalse(candidate.hasCell(0, 0));
            var offer = RingAtlasResume.prepare(candidate);
            var selection = RingAtlasResume.select(live, offer);
            assertTrue(RingAtlasResume.retain(candidate, offer, selection));
            assertFalse(candidate.hasCell(2047, 0));
            assertTrue(candidate.hasCell(1400, 0));
            var stream = new RingTerrainAtlasServer.ClientStream(null, live, -1);
            assertEquals(1024 - 2 * RingAtlasResume.TILES, stream.resume(selection));
            assertFalse(RingAtlasResume.verified(candidate, target, target, live.contentFingerprint()));
            while (stream.hasTiles()) {
                var t = stream.nextTile();
                candidate.applyTile(t.x(), t.z(), live.encodeTile(t.x(), t.z()));
            }
            assertTrue(RingAtlasResume.verified(candidate, target, target, live.contentFingerprint()));
            assertTrue(candidate.commitRevision(target));
            assertEquals(target, candidate.revision());
            assertArrayEquals(original, Files.readAllBytes(file));
        }
    }

    @Test void remoteOfferPreservesExactOnlyAdmissionAndRejectsBadBases(@TempDir Path temp) throws Exception {
        var file = temp.resolve("old.rwat.gz");
        var grid = full();
        grid.commitRevision(5);
        grid.save(file);
        var geometry = grid.geometry();
        long fp = grid.contentFingerprint();
        assertTrue(RingTerrainAtlas.loadDownloadCandidate(file, geometry, 42, 5, 1, fp)
                .orElseThrow().isComplete());
        var recent = RingTerrainAtlas.loadDownloadCandidate(file, geometry, 42,
                5 + RingTerrainAtlas.MAX_REPAIR_REVISIONS, 1, fp ^ 1);
        assertTrue(recent.isEmpty());
        var rewind = RingTerrainAtlas.loadDownloadCandidate(file, geometry, 42, 4, 1, fp).orElseThrow();
        assertFalse(rewind.isComplete());
        var selected = RingAtlasResume.select(grid, RingAtlasResume.prepare(rewind));
        assertEquals(32, selected.length);
        assertEquals(0, selected[0]);
        for (int i = 1; i < selected.length; i++) assertEquals(1, selected[i]);
        assertThrows(IOException.class, () -> RingTerrainAtlas.loadDownloadCandidate(file, geometry, 41, 5, 1, fp));
        assertTrue(RingTerrainAtlas.loadDownloadCandidate(file, geometry, 42, 5, 2, fp).isEmpty());
        grid.invalidateCell(0, 0);
        grid.save(file);
        assertTrue(RingTerrainAtlas.loadDownloadCandidate(file, geometry, 42, 2, 1, fp).isEmpty());
    }

    @Test void reconnectAfterMoveRepairsOldEditsAndStreamsNewEdits() throws IOException {
        var a = full();
        var copy = partial(a);
        copy.applyTile(50, 0, a.encodeTile(50, 0));
        var offer = RingAtlasResume.prepare(copy);
        assertFalse(copy.hasCell(50 * 16, 0));
        // Revisions alone cannot detect an edit in a different copy of the world.
        a.putCell(0, 0, 64, 0, 13, 0, 3, 0x1357);
        var selected = RingAtlasResume.select(a, offer);
        assertTrue(RingAtlasResume.retain(copy, offer, selected));
        assertFalse(copy.hasCell(0, 0));
        assertTrue(copy.hasCell(2047, 0));
        var order = RingAtlasTileOrder.around(a, -0.5, 0.1);
        var stream = new RingTerrainAtlasServer.ClientStream(null, a, -1, order);
        assertEquals(480, stream.resume(selected));
        // An edit to the very first skipped tile must still be sent.
        a.putCell(2047, 64, 181, 3);
        stream.queueChange(new TileCoordinate(127, 4));
        var tx = new RingAtlasTransfer(a.worldHash());
        var sent = new ArrayList<dev.ringworld.net.RingAtlasBatchPayload>();
        for (int tick = 0; tick < 100; tick++) {
            var status = tx.tick(a, stream, sent::add, 4, Runnable::run);
            if (status == RingAtlasTransfer.Status.FINISHED) break;
            assertEquals(RingAtlasTransfer.Status.BUSY, status);
            for (var p : sent) {
                RingAtlasBatch.apply(copy, p.data());
                tx.receipt(new RingAtlasBatchReceipt(p.worldHash(), p.stream(), p.sequence(), true));
            }
            sent.clear();
        }
        assertFalse(stream.hasTiles());
        assertTrue(copy.isComplete());
        assertEquals(a.contentFingerprint(), copy.contentFingerprint());
        assertEquals(9, tx.sent());
        for (int z = 0; z < a.tileRows(); z++) for (int x = 0; x < a.tileColumns(); x++) {
            assertArrayEquals(a.encodeTile(x, z), copy.encodeTile(x, z));
        }
    }

    @Test void offWorldSubscriptionUsesCanonicalBatchesAndRetainsLateReceipts() throws IOException {
        var atlas = full();
        var copy = partial(atlas);
        var offer = RingAtlasResume.prepare(copy);
        var selected = RingAtlasResume.select(atlas, offer);
        assertTrue(RingAtlasResume.retain(copy, offer, selected));
        // No player-relative tile order is available until the Overworld loads.
        var stream = new RingTerrainAtlasServer.ClientStream(null, atlas, -1, null);
        assertTrue(stream.canBatch(atlas));
        assertFalse(new RingTerrainAtlasServer.ClientStream(null, atlas, 12).canBatch(atlas));
        assertEquals(512, stream.resume(selected));
        var tx = new RingAtlasTransfer(atlas.worldHash());
        var sent = new ArrayList<dev.ringworld.net.RingAtlasBatchPayload>();
        for (int tick = 0; tick < 40; tick++) {
            var state = tx.tick(atlas, stream, sent::add, 1, Runnable::run);
            if (state == RingAtlasTransfer.Status.FINISHED) break;
            assertEquals(RingAtlasTransfer.Status.BUSY, state);
            for (var packet : sent) {
                RingAtlasBatch.apply(copy, packet.data());
                if (packet.sequence() == 1) {
                    // No delivery ticks run away from the Overworld. Only the
                    // in-flight receipt can release this slot while away.
                    atlas.putCell(0, 0, 191, 0x123456);
                    stream.queueChange(new TileCoordinate(0, 0));
                }
                tx.receipt(new RingAtlasBatchReceipt(packet.worldHash(), packet.stream(),
                        packet.sequence(), true));
            }
            sent.clear();
        }
        assertEquals(RingAtlasTransfer.Status.FINISHED,
                tx.tick(atlas, stream, p -> fail("unexpected replay"), 1, Runnable::run));
        assertTrue(copy.isComplete());
        assertFalse(stream.hasTiles());
        assertEquals(9, tx.sent());
        assertEquals(atlas.contentFingerprint(), copy.contentFingerprint());
    }

    @Test void partialSaveNeverReplacesCommittedCache(@TempDir Path directory) throws Exception {
        Path path = directory.resolve("world.rwat.gz");
        Path side = RingAtlasCacheWriter.partialPath(path);
        var writer = new RingAtlasCacheWriter();
        var a = full();
        writer.submit(path, a).join();
        var client = partial(a);
        var before = client.contentFingerprint();
        writer.interrupted(path, client);
        client.putCell(0, 0, 120, 22);
        writer.awaitPartial(path);
        assertEquals(a.contentFingerprint(), RingTerrainAtlas.load(path, a.geometry(), 42L).contentFingerprint());
        var reopened = RingTerrainAtlas.loadPartial(side, a.geometry(), 42L, 1).orElseThrow();
        assertEquals(before, reopened.contentFingerprint());
        assertTrue(RingTerrainAtlas.loadPartial(side, a.geometry(), 42L, 2).isEmpty());
        assertThrows(IOException.class, () -> RingTerrainAtlas.loadPartial(side, a.geometry(), 41L, 1));
        assertThrows(IllegalArgumentException.class, () -> writer.interrupted(path, a));
        assertTrue(RingTerrainAtlas.loadPartial(path, a.geometry(), 42L, 1).isEmpty());
        assertEquals(32, RingAtlasResume.select(a, RingAtlasResume.prepare(reopened)).length);
        Files.write(side, new byte[3]);
        assertThrows(IOException.class, () -> RingTerrainAtlas.loadPartial(side, a.geometry(), 42L, 1));
        writer.submit(path, a).join();
        assertFalse(Files.exists(side));
    }

    @Test void changedLightWaterAndDeckAllRequireFreshData() throws Exception {
        var a = full();
        var old = a.snapshot();
        var offer = RingAtlasResume.prepare(partial(a));
        a.putCell(0, 0, 64, 0, 11, 0, 3, 0x1357);
        a.putCell(0, 16, 80, 0, 12, 16, 4, 0x1357);
        a.putCell(0, 32, 96, 0, 12, 32, 3, 0x1358);
        var selected = RingAtlasResume.select(a, offer);
        for (int k : new int[]{0, 4, 8}) {
            assertEquals(0, selected[k]);
            assertEquals(1, RingAtlasResume.select(old, offer)[k]);
        }
        var copy = blank();
        old.copySnapshotTo(copy);
        assertArrayEquals(RingAtlasResume.select(old, offer), RingAtlasResume.select(copy, offer));
        a.copySnapshotTo(copy);
        assertArrayEquals(selected, RingAtlasResume.select(copy, offer));
        copy.clear();
        a.copyCheckpointCells(copy, 0, a.cellCount());
        copy.finishCheckpointCopy(a);
        assertArrayEquals(selected, RingAtlasResume.select(copy, offer));
        copy.clear();
        old.copyCheckpointCells(copy, 0, old.cellCount());
        copy.finishCheckpointCopy(old);
        assertArrayEquals(RingAtlasResume.select(old, offer), RingAtlasResume.select(copy, offer));
    }

    @Test void skipEmptyAndTinyDownloadsAndKeepPartialSnapshotsIndependent() throws Exception {
        var a = full();
        var copy = blank();
        assertFalse(RingAtlasResume.canSave(copy));
        assertFalse(RingAtlasResume.canSave(a));
        for (int x = 0; x < 32; x++) {
            assertFalse(RingAtlasResume.canSave(copy));
            copy.applyTile(x, 0, a.encodeTile(x, 0));
        }
        assertTrue(RingAtlasResume.canSave(copy));
        var oneGroup = copy.snapshot();
        copy.invalidateCell(-2048, 0);
        assertFalse(RingAtlasResume.canSave(copy));
        assertTrue(RingAtlasResume.canSave(oneGroup));
        assertEquals(1, RingAtlasResume.select(a, RingAtlasResume.prepare(oneGroup))[0]);
    }

    @Test void onlyTheCurrentCompleteGridCanCloseAResumedDownload() throws IOException {
        var source = full();
        var copy = partial(source);
        long fp = source.contentFingerprint();
        assertFalse(RingAtlasResume.verified(copy, 1, 2, copy.contentFingerprint()));
        assertFalse(RingAtlasResume.verified(source, 2, 1, fp));
        assertFalse(RingAtlasResume.verified(source, -1, 2, fp));
        assertTrue(RingAtlasResume.verified(source, 2, 2, fp));
        source.putCell(3, 4, 178, 15);
        assertFalse(RingAtlasResume.verified(source, 2, 3, fp));
        assertTrue(RingAtlasResume.verified(source, 2, 3, source.contentFingerprint()));
    }

    @Test void manyChangedGroupsUseWholeChunkCountersWithoutTouchingSharedPages() throws IOException {
        for (int circumference : new int[]{2048, 2096}) {
            var a = fill(new RingTerrainAtlas(new RingGeometry(128, circumference), 42L, 1));
            var copy = a.snapshot();
            // The first unresolved group stays entirely absent. Reject every other
            // complete group except the second one, including a short trailing group.
            copy.invalidateCell(0, 0);
            var offer = RingAtlasResume.prepare(copy);
            var original = copy.snapshot();
            long before = original.contentFingerprint();
            int tiles = a.tileColumns() * a.tileRows();
            for (int tile = 64; tile < tiles; tile += 32) {
                a.putCell(tile % a.tileColumns() * 16, tile / a.tileColumns() * 16, 215, 8);
            }
            var accepted = RingAtlasResume.select(a, offer);
            assertTrue(RingAtlasResume.retain(copy, offer, accepted));
            assertEquals(32, copy.presentChunkCount());
            assertEquals(32 * 256, copy.presentCount());
            assertEquals(before, original.contentFingerprint());
            assertTrue(original.hasCell(circumference - 1, 127));
            assertFalse(copy.hasCell(circumference - 1, 127));
            for (int tile = 0; tile < tiles; tile++) {
                int x = tile % a.tileColumns(), z = tile / a.tileColumns();
                assertEquals(tile / 32 == 1, copy.hasCell(x * 16, z * 16));
                if (tile / 32 != 1) copy.applyTile(x, z, a.encodeTile(x, z));
            }
            assertEquals(a.presentChunkCount(), copy.presentChunkCount());
            assertEquals(a.contentFingerprint(), copy.contentFingerprint());
            assertTrue(copy.isComplete());
        }
    }

    @Test void invalidAndExcessiveOffersCannotSuppressTiles() throws Exception {
        var a = fill(new RingTerrainAtlas(new RingGeometry(256, 4096), 42L, 2));
        var client = partial(a);
        byte[] offer = RingAtlasResume.prepare(client);
        assertEquals(0, RingAtlasResume.select(a, Arrays.copyOf(offer, offer.length - 1)).length);
        assertEquals(0, RingAtlasResume.select(a, new byte[RingAtlasResume.MAX_OFFER + 1]).length);
        assertEquals(0, RingAtlasResume.select(client, offer).length);
        var bogus = RingAtlasResume.select(a, offer);
        bogus[1] = 1;
        assertFalse(RingAtlasResume.retain(client, offer, bogus));
        byte[] invalid = offer.clone();
        invalid[0] = 2;
        assertEquals(0, RingAtlasResume.select(a, invalid).length);
        for (int i = 0; i < 8; i++) a.putCell(0, 16 * i, 50, 20);
        assertNotEquals(0, RingAtlasResume.select(a, offer).length);
        a.putCell(2047, 0, 44, 44);
        assertEquals(0, RingAtlasResume.select(a, offer).length);
    }
}

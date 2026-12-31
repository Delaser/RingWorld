package dev.ringworld.client;

import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainAtlasRequestPayload;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasRepairTest {
    private static final RingGeometry GEOMETRY = new RingGeometry(128, 1_024);

    private static RingTerrainAtlas terrain() {
        var atlas = new RingTerrainAtlas(GEOMETRY, 7L, 4);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            atlas.putCell(x, z, 63, 0x223344);
        }
        return atlas;
    }

    private static RingTerrainAtlasMetadataPayload target(RingTerrainAtlas atlas) {
        return new RingTerrainAtlasMetadataPayload(atlas.worldHash(), atlas.sampleStep(),
                atlas.columns(), atlas.rows(), RingTerrainAtlas.TILE_SIZE, atlas.presentCount(),
                atlas.isComplete(), atlas.revision(), atlas.contentFingerprint());
    }

    @Test void integratedJoinCanUseTheOwnersNewerCompleteRevision() {
        var live = terrain();
        var announced = target(live);
        live.putCell(1, 1, 84, 0x112233);
        assertNull(ClientRingState.integratedAtlasInstall(GEOMETRY, announced, live),
                "A changed fingerprint within the same revision is not a cache hit");
        live.advanceRevision();
        var join = ClientRingState.integratedAtlasInstall(GEOMETRY, announced, live);
        assertNotNull(join);
        assertFalse(join.repair());
        assertSame(join.visible(), join.subscription());
        assertNotSame(live, join.visible());
        assertEquals(live.revision(), join.subscription().revision());
        assertEquals(live.contentFingerprint(), join.subscription().contentFingerprint());
        assertTrue(ClientRingState.prepareAtlasInstall(GEOMETRY, announced, live.snapshot()).repair());
        live.putCell(1, 1, 91, 0x112233);
        assertEquals(84, join.visible().cellHeight(1, 1));
    }

    @Test void integratedJoinRejectsAnOlderIncompleteOrUnrelatedSource() {
        var live = terrain();
        var before = target(live);
        live.advanceRevision();
        assertNull(ClientRingState.integratedAtlasInstall(GEOMETRY, target(live), terrain()));
        assertNull(ClientRingState.integratedAtlasInstall(new RingGeometry(128, 2048), before, live));
        var unrelated = new RingTerrainAtlasMetadataPayload(8, before.sampleStep(), before.columns(),
                before.rows(), before.tileSize(), before.presentCells(), true, before.revision(),
                before.contentFingerprint());
        assertNull(ClientRingState.integratedAtlasInstall(GEOMETRY, unrelated, live));
        var partial = new RingTerrainAtlas(GEOMETRY, 7L, 4);
        partial.advanceRevision();
        assertNull(ClientRingState.integratedAtlasInstall(GEOMETRY, before, partial));
        assertNull(ClientRingState.integratedAtlasInstall(GEOMETRY, target(partial), live));
    }

    @Test void cacheHitUsesOneGridAndMissSubscribesWithItsOwnEmptyGrid() {
        var complete = terrain();
        var payload = target(complete);
        var hit = ClientRingState.prepareAtlasInstall(GEOMETRY, payload, complete);
        assertSame(complete, hit.visible());
        assertSame(complete, hit.subscription());
        assertFalse(hit.repair());
        var miss = ClientRingState.prepareAtlasInstall(GEOMETRY, payload, null);
        assertSame(miss.visible(), miss.subscription());
        assertFalse(miss.repair());
        assertEquals(0, miss.visible().presentCount());
        assertEquals(complete.sampleStep(), miss.visible().sampleStep());
        assertEquals(complete.worldHash(), miss.visible().worldHash());
    }

    @Test void olderCompleteCacheStaysPrivateUntilVerified() {
        var complete = terrain();
        var prior = terrain();
        complete.advanceRevision();
        var pending = ClientRingState.prepareAtlasInstall(GEOMETRY, target(complete), prior);
        assertTrue(pending.repair());
        assertSame(prior, pending.subscription());
        assertEquals(0, pending.visible().presentCount());
        assertNotSame(prior, pending.visible());
    }

    @Test void aRecentCompleteFileNeedsAnOrderedCommitAndExactContent(@TempDir Path temp) throws Exception {
        var file = temp.resolve("prior.rwat.gz");
        var server = terrain();
        server.save(file);
        server.putCell(1, 1, 81, 0x118821, 13, 0x123456, 2, 0x8322);
        server.advanceRevision();
        assertTrue(RingTerrainAtlas.loadMatchingCache(file, GEOMETRY, 7, 1, 4, server.contentFingerprint()).isEmpty());
        var privateCopy = RingTerrainAtlas.loadJoinCandidate(file, GEOMETRY, 7, 1, 4, server.contentFingerprint()).orElseThrow();
        var repair = new RingAtlasRepair(target(server), privateCopy, request -> fail("unexpected restart"));
        repair.received(0, 0, server.encodeTile(0, 0));
        assertEquals(0, privateCopy.revision());
        var verified = repair.finish(1);
        assertEquals(1, verified.revision());
        assertEquals(server.contentFingerprint(), verified.contentFingerprint());
        assertEquals(0x8322, verified.cellLayer(1, 1));
        assertEquals(13, verified.cellBlockLight(1, 1));
    }

    @Test void racesAndWrongCopiesAskForOneOrdinaryDownload() throws Exception {
        for (int problem = 0; problem < 4; problem++) {
            var cache = terrain();
            var server = cache.snapshot();
            server.putCell(1, 1, 95, 0xaa3322);
            server.advanceRevision();
            if (problem == 0) cache.putCell(50, 19, 83, 0x118821);
            var requests = new ArrayList<RingTerrainAtlasRequestPayload>();
            var repair = new RingAtlasRepair(target(server), cache, requests::add);
            if (problem != 1) repair.received(0, 0, server.encodeTile(0, 0));
            if (problem == 3) {
                for (int i = 0; i < RingTerrainAtlas.MAX_REPAIR_TILES; i++) {
                    repair.received(0, 0, server.encodeTile(0, 0));
                }
            }
            assertNull(repair.finish(problem == 2 ? 2 : 1));
            assertEquals(1, requests.size());
            assertFalse(requests.getFirst().cacheComplete());
            assertEquals(7, requests.getFirst().worldHash());
            assertEquals(0, cache.revision());
        }
    }

    @Test void wrongStepIncompleteSameRevisionMismatchAndOldFilesAreMisses(@TempDir Path temp) throws Exception {
        var file = temp.resolve("cache.rwat.gz");
        var cache = terrain();
        cache.save(file);
        long fp = cache.contentFingerprint();
        assertTrue(RingTerrainAtlas.loadJoinCandidate(file, GEOMETRY, 7, 1, 1, fp).isEmpty());
        assertTrue(RingTerrainAtlas.loadJoinCandidate(file, GEOMETRY, 7, 0, 4, fp ^ 1).isEmpty());
        assertTrue(RingTerrainAtlas.loadJoinCandidate(file, GEOMETRY, 7,
                RingTerrainAtlas.MAX_REPAIR_REVISIONS + 1, 4, fp).isEmpty());
        cache.invalidateCell(0, 0);
        cache.save(file);
        assertTrue(RingTerrainAtlas.loadJoinCandidate(file, GEOMETRY, 7, 1, 4, fp).isEmpty());
    }
}

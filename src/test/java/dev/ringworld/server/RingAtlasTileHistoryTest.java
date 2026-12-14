package dev.ringworld.server;

import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainAtlas;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class RingAtlasTileHistoryTest {
    private static RingTerrainAtlas terrain() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 1024), 71L, 2);
        for (int z = 0; z < atlas.rows(); z++) for (int x = 0; x < atlas.columns(); x++) {
            atlas.putCell(x, z, 63, 0x223344);
        }
        return atlas;
    }

    private static void publish(RingTerrainAtlas atlas, RingAtlasTileHistory history, TileCoordinate tile) {
        atlas.putCell(tile.x() * 16, tile.z() * 16, (int)atlas.revision() + 75, 0x228844);
        atlas.advanceRevision();
        history.published(atlas, Set.of(tile));
    }

    @Test void reconnectNeedsAProvenBaseAndReplaysEachChangedTileOnce() throws Exception {
        var history = new RingAtlasTileHistory();
        var atlas = terrain();
        var cache = atlas.snapshot();
        history.published(atlas, Set.of());
        var west = new TileCoordinate(31, 1);
        var east = new TileCoordinate(0, 1);
        publish(atlas, history, west);
        publish(atlas, history, east);
        publish(atlas, history, west);
        history.published(atlas, Set.of());
        assertTrue(history.since(atlas, 0, cache.contentFingerprint() ^ 1).isEmpty());
        assertTrue(history.since(atlas, 1, cache.contentFingerprint()).isEmpty());
        assertTrue(history.since(atlas.snapshot(), 0, cache.contentFingerprint()).isEmpty());
        var tiles = history.since(atlas, cache.revision(), cache.contentFingerprint());
        assertEquals(Set.of(west, east), tiles);
        for (var tile : tiles) cache.applyTile(tile.x(), tile.z(), atlas.encodeTile(tile.x(), tile.z()));
        assertEquals(atlas.contentFingerprint(), cache.contentFingerprint());
        // Unpublished data, even at the same revision, cannot be replayed.
        atlas.putCell(3, 5, 120, 0x001100);
        assertTrue(history.since(atlas, 0, terrain().contentFingerprint()).isEmpty());
    }

    @Test void missingPublicationAndInterruptionInvalidateTheChain() {
        var history = new RingAtlasTileHistory();
        var atlas = terrain();
        long first = atlas.contentFingerprint();
        history.published(atlas, Set.of());
        publish(atlas, history, new TileCoordinate(1, 0));
        atlas.advanceRevision();
        history.published(atlas, Set.of());
        assertTrue(history.since(atlas, 0, first).isEmpty());
        long next = atlas.contentFingerprint();
        atlas.invalidateCell(1, 3);
        history.published(atlas, Set.of());
        atlas.putCell(1, 3, 64, 0x345688);
        publish(atlas, history, new TileCoordinate(0, 0));
        assertTrue(history.since(atlas, 2, next).isEmpty());
    }

    @Test void eitherLimitFallsBackToTheFullStream() {
        var history = new RingAtlasTileHistory();
        var atlas = terrain();
        long first = atlas.contentFingerprint();
        history.published(atlas, Set.of());
        for (int i = 0; i < RingTerrainAtlas.MAX_REPAIR_REVISIONS; i++) {
            publish(atlas, history, new TileCoordinate(1, 0));
        }
        assertEquals(1, history.since(atlas, 0, first).size());
        publish(atlas, history, new TileCoordinate(1, 0));
        assertTrue(history.since(atlas, 0, first).isEmpty());
        long before = atlas.revision(), fingerprint = atlas.contentFingerprint();
        var batch = new HashSet<TileCoordinate>();
        for (int i = 0; i < RingTerrainAtlas.MAX_REPAIR_TILES; i++) {
            batch.add(new TileCoordinate(i % 32, i / 32));
        }
        atlas.advanceRevision();
        history.published(atlas, batch);
        assertEquals(batch, history.since(atlas, before, fingerprint));
        publish(atlas, history, new TileCoordinate(0, 2));
        assertTrue(history.since(atlas, before, fingerprint).isEmpty());
    }
}

package dev.ringworld.client;

import dev.ringworld.net.RingTerrainAtlasMetadataPayload;
import dev.ringworld.net.RingTerrainAtlasRequestPayload;
import dev.ringworld.world.RingTerrainAtlas;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * An older complete cache is never a display surface. Keep it private while
 * the ordinary progressive Atlas receives exactly the same ordered tiles.
 * Servers without history simply fill the progressive Atlas as before.
 */
final class RingAtlasRepair {
    private final RingTerrainAtlasMetadataPayload target;
    private final Consumer<RingTerrainAtlasRequestPayload> send;
    private RingTerrainAtlas candidate;
    private int received;

    RingAtlasRepair(RingTerrainAtlasMetadataPayload target, RingTerrainAtlas cache,
                    Consumer<RingTerrainAtlasRequestPayload> send) {
        if (!target.complete() || !cache.isComplete() || cache.worldHash() != target.worldHash()
                || target.sampleStep() != cache.sampleStep() || target.presentCells() != cache.cellCount()
                || target.columns() != cache.columns() || target.rows() != cache.rows()
                || target.tileSize() != RingTerrainAtlas.TILE_SIZE || cache.revision() >= target.revision()
                || target.revision() - cache.revision() > RingTerrainAtlas.MAX_REPAIR_REVISIONS) {
            throw new IllegalArgumentException("Invalid RingWorld repair base");
        }
        this.target = target;
        this.send = send;
        candidate = cache;
    }

    /** Apply only after the foreground Atlas validated the tile. */
    void received(int x, int z, byte[] data) throws IOException {
        if (candidate == null) return;
        if (++received > RingTerrainAtlas.MAX_REPAIR_TILES) {
            candidate = null;
            return;
        }
        candidate.applyTile(x, z, data);
    }

    /** Call once on an ordered commit if the regular stream is still incomplete.
     * A race or mismatch restarts with a cache miss, which cannot request another repair. */
    RingTerrainAtlas finish(long revision) throws IOException {
        RingTerrainAtlas result = candidate;
        candidate = null;
        if (revision == target.revision() && result != null && result.isComplete()
                && result.contentFingerprint() == target.contentFingerprint()) {
            result.commitRevision(revision);
            return result;
        }
        send.accept(new RingTerrainAtlasRequestPayload(target.worldHash(), 0L, false, target.contentFingerprint()));
        return null;
    }
}

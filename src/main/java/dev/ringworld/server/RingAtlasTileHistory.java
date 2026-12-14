package dev.ringworld.server;

import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingTerrainAtlas;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Recent complete Atlas publications for one world, newest change first.
 * Only coordinates and the identity on either side of a publication are
 * retained. Never keep chunks, tile bytes or old copies of the world.
 */
final class RingAtlasTileHistory {
    private record Change(long fromRevision, long fromFingerprint, List<TileCoordinate> tiles) {}
    private final ArrayDeque<Change> changes = new ArrayDeque<>();
    private RingTerrainAtlas owner;
    private long revision = -1;
    private long fingerprint;

    void published(RingTerrainAtlas atlas, Set<TileCoordinate> dirty) {
        if (!atlas.isComplete()) {
            owner = null;
            changes.clear();
            return;
        }
        if (owner == atlas && revision == atlas.revision() && fingerprint == atlas.contentFingerprint()) return;
        if (owner != atlas || atlas.revision() <= revision || dirty.isEmpty()
                || dirty.size() > RingTerrainAtlas.MAX_REPAIR_TILES) {
            changes.clear();
        } else {
            changes.addFirst(new Change(revision, fingerprint, List.copyOf(dirty)));
            while (!changes.isEmpty()
                    && atlas.revision() - changes.getLast().fromRevision() > RingTerrainAtlas.MAX_REPAIR_REVISIONS) {
                changes.removeLast();
            }
        }
        owner = atlas;
        revision = atlas.revision();
        fingerprint = atlas.contentFingerprint();
    }

    /** Empty means that the caller must use the ordinary cold stream. */
    Set<TileCoordinate> since(RingTerrainAtlas atlas, long fromRevision, long fromFingerprint) {
        if (owner != atlas || !atlas.isComplete() || revision != atlas.revision()
                || fingerprint != atlas.contentFingerprint() || fromRevision < 0 || fromRevision >= revision
                || revision - fromRevision > RingTerrainAtlas.MAX_REPAIR_REVISIONS) return Set.of();
        var result = new LinkedHashSet<TileCoordinate>();
        for (Change change : changes) {
            if (change.fromRevision() < fromRevision) break;
            result.addAll(change.tiles());
            if (result.size() > RingTerrainAtlas.MAX_REPAIR_TILES) break;
            if (change.fromRevision() == fromRevision && change.fromFingerprint() == fromFingerprint) return result;
        }
        return Set.of();
    }
}

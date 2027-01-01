package dev.ringworld.world;

import java.nio.ByteBuffer;
import java.util.BitSet;

/** A disposable cache of complete canonical tile groups, independent of send order.
 * Each offer is validated against the current owner. No history or retained player
 * state is needed, even after the server restarts or the player moves. */
public final class RingAtlasResume {
    public static final int TILES = 32;
    private static final int SIDE = RingTerrainAtlas.TILE_SIZE;
    private static final int RECORD = 1 + Long.BYTES;
    public static final int MAX_GROUPS = 2048;
    public static final int MAX_OFFER = MAX_GROUPS * RECORD;
    // Keep invalidation on the client owner bounded. Larger disagreements go cold.
    private static int repairLimit(RingTerrainAtlas atlas) {
        // At most 2 MiB of presence flags, or 65,536 individual cells.
        return atlas.resumeTilesMatchChunks() ? 256 : 8;
    }

    private RingAtlasResume() {}

    private static int tiles(RingTerrainAtlas atlas) { return atlas.tileColumns() * atlas.tileRows(); }

    private static int count(RingTerrainAtlas atlas) {
        return (tiles(atlas) + TILES - 1) / TILES;
    }

    private static boolean full(RingTerrainAtlas atlas, int group) {
        int end = Math.min(tiles(atlas), (group + 1) * TILES);
        for (int tile = group * TILES; tile < end; tile++) {
            if (atlas.tileSamples(tile) != SIDE * SIDE) return false;
        }
        return true;
    }

    private static void forget(RingTerrainAtlas atlas, int group) {
        int end = Math.min(tiles(atlas), (group + 1) * TILES);
        for (int tile = group * TILES; tile < end; tile++) {
            if (atlas.tileSamples(tile) == 0) continue;
            int x = tile % atlas.tileColumns() * SIDE;
            int z = tile / atlas.tileColumns() * SIDE;
            for (int row = z; row < z + SIDE; row++) {
                for (int col = x; col < x + SIDE; col++) atlas.invalidateCell(col, row);
            }
        }
    }

    /** Skip the potentially large disk write when a brief connection produced no reusable group. */
    public static boolean canSave(RingTerrainAtlas partial) {
        if (partial.isComplete() || partial.revision() != 0L || !RingAtlasBatch.supported(partial)
                || count(partial) > MAX_GROUPS) return false;
        for (int g = 0; g < count(partial); g++) if (full(partial, g)) return true;
        return false;
    }

    /** Cache-reader thread only, before publishing anything. Discard partial groups. */
    public static byte[] prepare(RingTerrainAtlas partial) {
        if (!RingAtlasBatch.supported(partial) || partial.isComplete() || count(partial) > MAX_GROUPS) {
            return new byte[0];
        }
        var offer = ByteBuffer.allocate(count(partial) * RECORD);
        for (int g = 0; g < count(partial); g++) {
            if (!full(partial, g)) {
                forget(partial, g);
                offer.put((byte)0).putLong(0L);
            } else {
                offer.put((byte)1).putLong(partial.resumeFingerprint(g));
            }
        }
        return partial.presentCount() == 0 ? new byte[0] : offer.array();
    }

    /** Server owner only. Empty result means use the ordinary cold subscription. */
    public static byte[] select(RingTerrainAtlas live, byte[] offer) {
        int size = count(live);
        if (!live.isComplete() || !RingAtlasBatch.supported(live)
                || size > MAX_GROUPS || offer.length != size * RECORD) return new byte[0];
        var input = ByteBuffer.wrap(offer);
        byte[] accepted = new byte[size];
        int kept = 0;
        int repairs = 0;
        for (int g = 0; g < size; g++) {
            byte present = input.get();
            long fingerprint = input.getLong();
            if (present == 0 && fingerprint == 0L) continue;
            if (present != 1) return new byte[0];
            if (live.resumeFingerprint(g) == fingerprint) {
                accepted[g] = 1;
                kept++;
            } else if (++repairs > repairLimit(live)) {
                return new byte[0];
            }
        }
        return kept == 0 || kept == size ? new byte[0] : accepted;
    }

    /** A later edit can advance the revision. An older commit cannot close this download. */
    public static boolean verified(RingTerrainAtlas grid, long acceptedRevision, long finalRevision, long fingerprint) {
        return acceptedRevision >= 0L && finalRevision >= acceptedRevision
                && grid.isComplete() && grid.contentFingerprint() == fingerprint;
    }

    /** Remove accepted coordinates from the initial set. Later edits must queue normally. */
    public static void skip(BitSet initial, byte[] accepted) {
        for (int g = 0; g < accepted.length; g++) {
            if (accepted[g] == 1) initial.clear(g * TILES, (g + 1) * TILES);
        }
    }

    /** The server may reject a group but never add one the client did not offer. */
    public static boolean retain(RingTerrainAtlas partial, byte[] offer, byte[] accepted) {
        int n = count(partial);
        if (n > MAX_GROUPS || accepted.length != n || offer.length != n * RECORD) return false;
        int repairs = 0;
        for (int g = 0; g < n; g++) {
            byte proposed = offer[g * RECORD];
            if (proposed != 0 && (proposed != 1 || !full(partial, g))) return false;
            if (accepted[g] == proposed) continue;
            if (accepted[g] != 0 || proposed != 1 || ++repairs > repairLimit(partial)) return false;
        }
        for (int g = 0; g < n; g++) {
            if (accepted[g] != 0 || offer[g * RECORD] == 0) continue;
            if (partial.resumeTilesMatchChunks()) partial.discardResumeGroup(g);
            else forget(partial, g);
        }
        return partial.presentCount() > 0;
    }
}

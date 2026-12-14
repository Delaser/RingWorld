package dev.ringworld.server;

import dev.ringworld.server.RingAtlasPregenerationService.TileCoordinate;
import dev.ringworld.world.RingTerrainAtlas;

import java.util.LinkedHashSet;
import java.util.Set;

/** Server-thread queue that keeps changed tiles visible until the adapter drains them. */
final class RingAtlasDirtyTileQueue {
    private final Set<TileCoordinate> tiles = new LinkedHashSet<>();
    private TileCoordinate last;

    /** A normal chunk capture visits up to 256 consecutive cells of one tile. */
    void publishCell(int column, int row) {
        int x = column / RingTerrainAtlas.TILE_SIZE;
        int z = row / RingTerrainAtlas.TILE_SIZE;
        if (last == null || last.x() != x || last.z() != z) {
            publish(new TileCoordinate(x, z));
        }
    }

    void publish(TileCoordinate tile) {
        tiles.add(tile);
        last = tile;
    }

    boolean hasPending() { return !tiles.isEmpty(); }
    Set<TileCoordinate> drain() {
        if (tiles.isEmpty()) return Set.of();
        Set<TileCoordinate> published = Set.copyOf(tiles);
        tiles.clear();
        last = null;
        return published;
    }
}

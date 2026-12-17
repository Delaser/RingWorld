package dev.ringworld.server;

import dev.ringworld.world.RingTerrainAtlas;

/**
 * Dense downloads fill the handoff around the joining player first. Each
 * band covers at most 1,024 blocks of circumference, split between the two
 * directions. Traverse whole row runs to keep page copies and GPU patches
 * local. A fixed starting point guarantees progress even during flight.
 */
record RingAtlasTileOrder(int columns, int rows, int bandWidth, int centreX, int centreZ) {
    static RingAtlasTileOrder around(RingTerrainAtlas atlas, double x, double z) {
        int side = atlas.sampleStep() * RingTerrainAtlas.TILE_SIZE;
        int column = (int)Math.floor(atlas.geometry().wrapX(x) / side);
        int row = (int)Math.floor((z - atlas.geometry().minWidthZ()) / side);
        return new RingAtlasTileOrder(atlas.tileColumns(), atlas.tileRows(), 1_024 / side,
                clampInt(column, 0, atlas.tileColumns() - 1), clampInt(row, 0, atlas.tileRows() - 1));
    }

    /** Map a sequential ordinal to a unique canonical tile bit. No sorting or per-player index array. */
    int index(int ordinal) {
        if (ordinal >= columns * rows) return -1;
        int bandSize = bandWidth * rows;
        int first = ordinal / bandSize * bandWidth;
        int width = Math.min(bandWidth, columns - first);
        int inside = ordinal % bandSize;
        int column = Math.floorMod(centreX + offset(first + inside % width), columns);
        int distance = inside / width;
        int shoulder = Math.min(centreZ, rows - 1 - centreZ);
        // X wraps, Z stops at the walls. Once one side runs out, keep
        // advancing along the other without mirroring or repeating a row.
        int row = distance <= 2 * shoulder ? centreZ + offset(distance)
                : centreZ == shoulder ? distance : rows - 1 - distance;
        return row * columns + column;
    }

    private static int offset(int ordinal) {
        return (ordinal & 1) == 0 ? ordinal / 2 : -(ordinal / 2 + 1);
    }

    private static int clampInt(long x, int min, int max) { return (int)Math.max(min, Math.min(max, x)); }
}

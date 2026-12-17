package dev.ringworld.world;

import java.util.Arrays;

/**
 * Format 11 records at most one upper interval per two-by-two footprint,
 * at its odd X, odd Z block. High can have more ground vertices than
 * that. Give each interval one roof and let its incident vertices share
 * the same floor. Keep the underlying full-resolution terrain and water.
 */
final class RingSurfaceLayerGrid {
    // Limit the extra grid to the existing maximum Medium lattice.
    static final int MAX_COLUMNS = 8_192;
    static final int MAX_ROWS = 128;

    final int segments;
    final int rows;
    final int[] groundX;
    final int[] groundRow;
    final int[] sampleX;
    final int[] sampleZ;
    final float[] edgesZ;
    final int stride;
    final int west;
    private final int circumference;

    RingSurfaceLayerGrid(RingGeometry geometry, int groundSegments, int bands, double minZ, double maxZ,
                         double innerMin, double innerMax, int[] visibleColumns, int prefix) {
        circumference = geometry.circumferenceBlocks();
        int width = geometry.widthBlocks();
        segments = Math.min(Math.min(circumference / 2, MAX_COLUMNS), groundSegments);
        rows = Math.min(Math.min(width / 2, MAX_ROWS), bands);
        // Centring around actual odd block centres puts a two-block
        // footprint's shared edges half a block past integer zero.
        groundX = new int[groundSegments + 1];
        // A page may straddle the wall and the first few crowns. Keep
        // those columns in their original slots, their eastern boundary
        // and the western neighbour across zero. Compact the rest.
        if (prefix >= segments) visibleColumns = null;
        int[] slots = visibleColumns == null ? null : new int[segments];
        int used = 0;
        if (slots != null) {
            Arrays.fill(slots, -1);
            if (prefix > 0) {
                for (int i = 0; i <= prefix; i++) slots[i] = used++;
                if (slots[segments - 1] < 0) slots[segments - 1] = used++;
            }
        }
        for (int i = 0; i <= groundSegments; i++) {
            if (visibleColumns != null && visibleColumns[i] < 0) continue;
            double x = (double)i * circumference / groundSegments;
            int column = Math.floorMod((int)Math.floor((x - 0.5) * segments / circumference), segments);
            if (visibleColumns == null) {
                groundX[i] = column;
            } else {
                if (slots[column] == -1) slots[column] = used++;
                groundX[i] = slots[column];
            }
        }
        west = slots == null ? segments - 1 : slots[segments - 1];
        // Full grids duplicate the first X column for the closed side.
        stride = visibleColumns == null ? segments + 1 : used;
        sampleX = new int[stride];
        for (int i = 0; i < segments; i++) {
            int slot = visibleColumns == null ? i : slots[i];
            if (slot >= 0) sampleX[slot] = sample(i, segments, circumference);
        }
        if (visibleColumns == null) sampleX[segments] = sampleX[0];

        // Rows 0 and rows+1 are empty neighbours. Do not let a crown
        // outside the playable interval pull down either rim closure.
        edgesZ = new float[rows + 2];
        sampleZ = new int[rows + 2];
        Arrays.fill(sampleZ, -1);
        for (int i = 0; i <= rows; i++) {
            double z = geometry.minWidthZ() + 0.5 + (double)i * width / rows;
            edgesZ[i + 1] = (float)Math.max(innerMin, Math.min(innerMax, z));
            if (i == rows) break;
            int row = sample(i, rows, width);
            double centre = geometry.minWidthZ() + row + 0.5;
            if (centre >= innerMin && centre < innerMax) sampleZ[i + 1] = row;
        }
        groundRow = new int[bands + 1];
        for (int band = 1; band < bands; band++) {
            double z = minZ + (double)band * (maxZ - minZ) / bands;
            int row = (int)Math.floor((z - geometry.minWidthZ() - 0.5) * rows / width);
            if (row >= 0 && row < rows) groundRow[band] = (row + 1) * stride;
        }
    }

    private static int sample(int index, int count, int size) {
        // Select the nearest captured interval to the centre, never an
        // adjacent even cell with no layer record.
        return 2 * (int)Math.floor((index + 0.5) * size / (2.0 * count)) + 1;
    }

    double edgeU(int column) {
        return (double)column / segments + 0.5 / circumference;
    }
}

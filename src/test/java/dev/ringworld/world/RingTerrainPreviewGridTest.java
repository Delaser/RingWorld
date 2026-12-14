package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.*;

class RingTerrainPreviewGridTest {
    private static int height(int x, int z) {
        return ((x * 29 + z * 7) & 127) - 9;
    }

    private static int biome(int x, int y, int z) {
        return x * 7001 ^ y * 191 ^ z * 13003;
    }

    private static int color(int biome, int x, int z, int height, int seaLevel) {
        return (biome ^ x * 1103 ^ z * 3037 ^ height * 137 ^ seaLevel) & 0xFFFFFF;
    }

    @Test void matchesIndependentPerPixelBiomeAndTintWithUnequalHeights() {
        for (var geometry : new RingGeometry[]{new RingGeometry(128, 2048), new RingGeometry(256, 16384)}) {
            for (var stage : RingTerrainPreviewStage.values()) {
                int[] queries = {0};
                var result = RingTerrainPreviewGrid.sample(81, geometry, stage, 63,
                        RingTerrainPreviewGridTest::height, (x, y, z) -> {
                            queries[0]++;
                            return biome(x, y, z);
                        }, RingTerrainPreviewGridTest::color);
                int cols = Math.min(stage.colorColumns(), geometry.circumferenceBlocks());
                int rows = Math.min(stage.colorRows(), geometry.widthBlocks());
                int tw = Math.min(cols, stage.terrainColumns()), th = Math.min(rows, stage.terrainRows());
                assertEquals(cols, result.columns());
                assertEquals(rows, result.rows());
                for (int row = 0; row < rows; row++) {
                    int z = geometry.minWidthZ() + (int)((row + 0.5) * geometry.widthBlocks() / rows);
                    int tz = (int)((row + 0.5) * th / rows);
                    int hz = geometry.minWidthZ() + (int)((tz + 0.5) * geometry.widthBlocks() / th);
                    for (int col = 0; col < cols; col++) {
                        int x = (int)((col + 0.5) * geometry.circumferenceBlocks() / cols);
                        int tx = (int)((col + 0.5) * tw / cols);
                        int hx = (int)((tx + 0.5) * geometry.circumferenceBlocks() / tw);
                        int height = height(hx, hz);
                        int biome = biome(x >> 2, Math.max(height, 63) >> 2, z >> 2);
                        assertEquals(color(biome, x, z, height, 63), result.color(col, row));
                        assertEquals((float)Math.max(1, height), result.height(col, row));
                    }
                }
                if (cols == geometry.circumferenceBlocks()) {
                    assertTrue(queries[0] <= result.cellCount() / 2);
                }
            }
        }
    }

    @Test void cancellationDoesNotFinishAnEntireUltraRow() {
        int[] heights = {0};
        try {
            assertThrows(CancellationException.class, () -> RingTerrainPreviewGrid.sample(
                    1, new RingGeometry(256, 16384), RingTerrainPreviewStage.ULTRA, 63, (x, z) -> {
                        heights[0]++;
                        if (heights[0] == 1) Thread.currentThread().interrupt();
                        return 64;
                    }, RingTerrainPreviewGridTest::biome, RingTerrainPreviewGridTest::color));
            assertTrue(Thread.currentThread().isInterrupted());
            assertTrue(heights[0] >= 1 && heights[0] <= 16);
        } finally {
            Thread.interrupted();
        }
    }
}

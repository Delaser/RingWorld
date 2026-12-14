package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfaceLayerGridTest {
    @Test void oneCrownCoversItsTwoBlockFootprintAcrossTheWrap() {
        var g = new RingGeometry(128, 2048);
        var grid = new RingSurfaceLayerGrid(g, 2048, 128, -59.5, 59.5, -59, 59, null, Integer.MAX_VALUE);
        assertEquals(1024, grid.segments);
        assertEquals(64, grid.rows);
        assertEquals(1, grid.sampleX[0]);
        assertEquals(1, grid.sampleX[grid.segments]);
        assertEquals(2047, grid.sampleX[grid.groundX[0]]);
        assertEquals(grid.groundX[0], grid.groundX[2048]);
        assertEquals(grid.groundX[1], grid.groundX[2]);
        assertEquals(grid.groundX[0], grid.groundX[2047]);
        assertEquals(0.5, grid.edgeU(0) * 2048, 1e-8);
        assertEquals(1, grid.edgeU(grid.segments) - grid.edgeU(0), 1e-8);
        assertEquals(0, grid.groundRow[0]);
        assertEquals(0, grid.groundRow[128]);
        assertEquals(63, grid.sampleZ[grid.groundRow[64] / grid.stride]);
    }

    @Test void highFacesUseOnlyCapturedIntervalsInsideBothWallsAtAllSizes() {
        for (int length : new int[]{1024, 2064, 16384, 16400, 32768}) {
            for (int width : new int[]{128, 144, 256, 512, 2048}) {
                var g = new RingGeometry(width, length);
                var p = RingLodQuality.HIGH.profile(g, 64);
                int cols = p.circumferenceSegments(), bands = p.widthBands();
                double min = g.minWidthZ() + 5, max = g.maxWidthZ() + 1 - 5;
                var grid = new RingSurfaceLayerGrid(g, cols, bands, min - 0.5, max + 0.5, min, max, null, Integer.MAX_VALUE);
                assertTrue(grid.segments <= 8192 && grid.rows <= 128);
                for (int x = 0; x < cols; x++) {
                    int c = grid.sampleX[grid.groundX[x]];
                    assertEquals(1, c & 1);
                    assertTrue(c >= 0 && c < length);
                    // Changes invalidate the two adjacent ground segments on each side.
                    double sampleOnMesh = (double)c * cols / length;
                    double gap = Math.abs(sampleOnMesh - x);
                    assertTrue(Math.min(gap, cols - gap) <= 2.0);
                }
                for (int row = 1; row <= grid.rows; row++) {
                    if (grid.sampleZ[row] < 0) continue;
                    assertEquals(1, grid.sampleZ[row] & 1);
                    assertTrue(grid.edgesZ[row] >= min && grid.edgesZ[row + 1] <= max);
                    assertTrue(grid.edgesZ[row] < grid.edgesZ[row + 1]);
                }
            }
        }
    }

    @Test void retainedLayerPagesNeedOnlyVisibleGroundColumns() {
        var g = new RingGeometry(128, 2048);
        int[] visible = new int[2049];
        Arrays.fill(visible, -1);
        for (int x : new int[]{0, 7, 8, 2047, 2048}) visible[x] = x;
        var grid = new RingSurfaceLayerGrid(g, 2048, 128, -59.5, 59.5, -59, 59, visible, 0);
        assertEquals(2, grid.stride);
        assertEquals(2047, grid.sampleX[grid.groundX[0]]);
        assertEquals(7, grid.sampleX[grid.groundX[8]]);
    }

    @Test void mixedPageKeepsOnlyTheRequiredPrefixAndItsTwoNeighbours() {
        var g = new RingGeometry(128, 2048);
        int[] visible = new int[2049];
        Arrays.fill(visible, -1);
        for (int x : new int[]{0, 7, 8, 999, 1000, 2047, 2048}) visible[x] = x;
        var grid = new RingSurfaceLayerGrid(g, 2048, 128, -59.5, 59.5, -59, 59, visible, 14);
        assertEquals(17, grid.stride);
        for (int i = 0; i <= 14; i++) assertEquals(2 * i + 1, grid.sampleX[i]);
        assertEquals(2047, grid.sampleX[grid.west]);
        assertEquals(grid.west, grid.groundX[2048]);
        assertEquals(999, grid.sampleX[grid.groundX[1000]]);
        assertEquals(grid.groundX[999], grid.groundX[1000]);
    }
}

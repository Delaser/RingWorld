package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfacePlaceholderTest {
    @Test
    void zeroCellAtlasProducesUniformOpaqueNeutralSurface() {
        RingGeometry geometry = new RingGeometry(128, 2_048);
        RingSurfacePlaceholder.Surface first = RingSurfacePlaceholder.resolve(
                new RingTerrainAtlas(geometry, 11L));
        RingSurfacePlaceholder.Surface repeat = RingSurfacePlaceholder.resolve(
                new RingTerrainAtlas(geometry, 11L));
        assertArrayEquals(first.argb(), repeat.argb());
        for (int pixel : first.argb()) {
            assertEquals(0xFF000000 | RingSurfacePlaceholder.NEUTRAL_GREY, pixel);
        }
    }

    @Test
    void knownCellsAreVisibleWhileMissingCellsWaitForTheSeedPreview() {
        RingGeometry geometry = new RingGeometry(128, 2_048);
        RingTerrainAtlas atlas = new RingTerrainAtlas(geometry, 42L);
        atlas.putCell(0, 0, 91, 0x123456);
        atlas.putCell(atlas.columns() - 1, 0, 87, 0x654321);

        RingSurfacePlaceholder.Surface surface = RingSurfacePlaceholder.resolve(atlas);
        assertEquals(0xFF123456, surface.argb()[0]);
        assertEquals(91F, surface.heights()[0]);
        assertEquals(0xFF654321, surface.argb()[atlas.columns() - 1]);
        assertEquals(0xFF000000 | RingSurfacePlaceholder.NEUTRAL_GREY, surface.argb()[1]);
        assertEquals((float)RingGeometry.SURFACE_Y, surface.heights()[1]);
    }

    @Test
    void mixedPreviewOverwritesScratchAcrossWholeAndPartialRowGroups() {
        RingTerrainAtlas atlas = new RingTerrainAtlas(new RingGeometry(128, 2_048), 17L, 1);
        RingTerrainPreview preview = new RingTerrainPreview(17L, 2, 2,
                new int[]{0x135724, 0x246813, 0xABCD00, 0x00CDEF}, new short[]{61, 90, 68, 127});
        int width = atlas.columns();
        int rows = 131;
        RingSurfacePlaceholder.Surface scratch = RingSurfacePlaceholder.resolve(atlas, width, rows);
        for (int y = 0; y < atlas.rows(); y++) {
            atlas.putCell(y, y, 80 + y, 0x101010 + y);
        }
        RingSurfacePlaceholder.Surface result = RingSurfacePlaceholder.resolve(atlas, width, rows, preview, scratch);
        assertSame(scratch.argb(), result.argb());
        assertSame(scratch.heights(), result.heights());
        for (int y = 0; y < rows; y++) {
            int sourceY = (int)((y + 0.5) * atlas.rows() / rows);
            for (int x = 0; x < width; x++) {
                int rgb = x == sourceY ? 0x101010 + sourceY : preview.sampleColor(x, y, width, rows);
                float height = x == sourceY ? 80 + sourceY : preview.sampleHeight(x, y, width, rows);
                assertEquals(0xFF000000 | rgb, result.argb()[y * width + x]);
                assertEquals(height, result.heights()[y * width + x]);
            }
        }
    }

    @Test
    void resamplesToTheBoundedGpuProfileWithoutChangingOpacity() {
        RingTerrainAtlas atlas = new RingTerrainAtlas(new RingGeometry(512, 32_768), 91L);
        RingSurfacePlaceholder.Surface surface = RingSurfacePlaceholder.resolve(atlas, 256, 32);
        assertEquals(256, surface.columns());
        assertEquals(32, surface.rows());
        assertEquals(256 * 32, surface.argb().length);
        for (int pixel : surface.argb()) assertEquals(0xFF, pixel >>> 24);
    }

}

package dev.ringworld.client.render;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingIndustrialElements;
import dev.ringworld.world.RingTerrainAtlas;
import dev.ringworld.world.RingWallStyle;
import dev.ringworld.world.RingWallPattern;
import java.util.Random;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingWallRowsTest {
    private static RingTerrainAtlas terrain() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 19L, 2);
        for (int z = 0; z < atlas.rows(); z++) {
            for (int x = 0; x < atlas.columns(); x++) {
                if (x % 7 != 2) atlas.putCell(x, z, 54 + (z + x) % 23, 0x446630);
            }
        }
        return atlas;
    }

    @Test
    void allFacesAndMipsMatchTheOriginalIndependentStripBuilder() {
        // Recorded from the full-size NativeImage builder before streaming.
        // Include partial terrain, repeated rows, singleton and odd mip widths.
        assertEquals(0x748d56d27d4bd04bL, hash(RingWallStyle.DEFAULT, 1, 7));
        assertEquals(0x665ea1886d713699L, hash(RingWallStyle.DEFAULT, 264, 197));
        assertEquals(0x82d775021ad9d1f7L, hash(RingWallStyle.DEFAULT, 2097, 160));
        assertLegacyRim();
        assertEquals(0x57c10f815bf4bb79L, hash(RingWallStyle.custom(1,
                RingWallStyle.Palette.INDUSTRIAL, RingWallStyle.Pattern.ENGINEERED, 100), 264, 197));
        assertEquals(0xe0b6bb0fb7459a49L, hash(RingWallStyle.custom(32,
                RingWallStyle.Palette.ALLOY, RingWallStyle.Pattern.PANELS, 20), 264, 197));
    }

    private static long hash(RingWallStyle style, int columns, int height) {
        int[] palette = new int[100];
        Random random = new Random(42);
        for (int i = 0; i < palette.length; i++) palette[i] = random.nextInt(0x1000000);
        int rows = Integer.highestOneBit(height - 1) * 2;
        int n = Integer.numberOfTrailingZeros(rows) + 1;
        int[][] levels = new int[n][];
        boolean[][] written = new boolean[n][];
        for (int i = 0; i < n; i++) {
            written[i] = new boolean[(4 * rows) >> i];
            levels[i] = new int[written[i].length * Math.max(1, columns >> i)];
        }
        RingWallTexture.writeRows(terrain(), style, Long.MIN_VALUE + 2191L, -64, height - 64, columns,
                rows, palette, () -> false, (level, y, pixels, start) -> {
                    assertFalse(written[level][y]);
                    written[level][y] = true;
                    int width = Math.max(1, columns >> level);
                    System.arraycopy(pixels, start, levels[level], y * width, width);
                });
        long hash = 0xCBF29CE484222325L;
        for (int i = 0; i < n; i++) {
            for (boolean row : written[i]) assertTrue(row);
            for (int color : levels[i]) hash = (hash ^ color) * 0x100000001B3L;
        }
        return hash;
    }

    @Test
    void precomputedPanelsAgreeWithGenerationOnBothSidesOfTheWrap() {
        for (var pattern : RingWallStyle.Pattern.values()) {
            var style = RingWallStyle.custom(12, RingWallStyle.Palette.INDUSTRIAL, pattern, 15);
            for (int x : new int[]{-2049, -1, 0, 3, 66, 67, 1513, 2047, 2048}) {
                for (int depth : new int[]{0, 11}) {
                    var column = RingWallPattern.materialColumn(style, x, depth, 2048, 177L);
                    for (int y = -64; y < 144; y++) {
                        assertEquals(RingWallPattern.materialRoll(style, x, y, depth, 2048, 177L), column.applyAsInt(y));
                    }
                }
            }
        }
    }

    @Test
    void lanternsMatchGeneratedBlocksAndFadeByAreaOnAllFaces() {
        var style = RingWallStyle.custom(5, RingWallStyle.Palette.INDUSTRIAL,
                RingWallStyle.Pattern.MASONRY, 25);
        int[] palette = new int[101];
        palette[100] = 0xB6DBCA;
        long seed = 297L;
        int columns = 2048;
        int rows = 128;
        int[] lamps = new int[4];
        int[] litMip = new int[4];
        RingWallTexture.writeRows(terrain(), style, seed, -64, 64, columns, rows, palette,
                () -> false, (level, y, pixels, start) -> {
                    int face = y / (rows >> level);
                    int depth = face < 2 ? 4 : 0;
                    if (level == 0) {
                        int blockY = (y % rows) - 64;
                        for (int x = 0; x < columns; x++) {
                            boolean lamp = RingWallPattern.rareAccent(style, x, blockY, depth, columns, seed, 1)
                                    && blockY < 64 - RingWallPattern.topCollapseDepth(style, x, depth, columns, seed);
                            if (lamp) lamps[face]++;
                            assertEquals(lamp ? 0x00B6DBCA : 0xFF000000, pixels[start + x]);
                        }
                    } else if (level == 1) {
                        for (int x = 0; x < columns / 2; x++)
                            litMip[face] += 255 - (pixels[start + x] >>> 24);
                    }
                });
        for (int i = 0; i < 4; i++) {
            assertTrue(lamps[i] > 100);
            assertEquals(255.0 * lamps[i] / 4, litMip[i], lamps[i] * 0.5);
        }
        assertEquals(lamps[0], lamps[1]);
        assertEquals(lamps[2], lamps[3]);
        assertNotEquals(lamps[0], lamps[2]);
    }

    @Test
    void aCanopyDoesNotExposeLampsBehindIndustrialBracesOrRecesses() {
        var canopy = new RingWallTexture.Anchor(80, 63);
        var brace = new RingIndustrialElements.Feature(5, 720, 0);
        var bay = new RingIndustrialElements.Feature(7, 729, -9);
        assertTrue(canopy.coversLamp(brace, 76, 96, 5));
        assertTrue(canopy.coversLamp(bay, 76, 96, 5));
        assertFalse(canopy.coversLamp(brace, 62, 96, 5));
        assertFalse(canopy.coversLamp(brace, 76, 85, 5));
        assertFalse(canopy.coversLamp(brace, 76, 96, 1));
        assertFalse(canopy.coversLamp(new RingIndustrialElements.Feature(5, 720, 8), 76, 96, 5));
        assertFalse(new RingWallTexture.Anchor(80, 80).coversLamp(bay, 76, 96, 5));
    }

    @Test
    void changingTheLowerAnchorInvalidatesTheWallEvenWhenTheHighestSampleIsUnchanged() {
        var atlas = new RingTerrainAtlas(new RingGeometry(128, 2048), 19L, 1);
        var style = RingWallStyle.DEFAULT;
        var palette = new int[101];
        int x = RingIndustrialElements.feature(0, 2048, 297, 0).centerX();
        int row = style.thicknessBlocks() + 3;
        atlas.putCell(x, row, 80, 0x444444);
        atlas.putCell(x + 1, row + 1, 70, 0x444444);
        var first = RingWallTexture.contentKey(atlas, style, 297, -64, 96, 2048, palette);
        atlas.putCell(x + 1, row + 1, 63, 0x444444);
        assertNotEquals(first, RingWallTexture.contentKey(atlas, style, 297, -64, 96, 2048, palette));
        atlas.putCell(x + 1, row + 1, 70, 0x444444);
        assertEquals(first, RingWallTexture.contentKey(atlas, style, 297, -64, 96, 2048, palette));
    }

    @Test
    void cancelledBuildStopsBeforeEmittingAnotherBaseRow() {
        int[] written = {0};
        assertThrows(CancellationException.class, () -> RingWallTexture.writeRows(
                terrain(), RingWallStyle.DEFAULT, 1L, -64, 96, 512, 256, new int[100],
                () -> written[0] != 0, (level, y, row, start) -> written[0]++));
        assertEquals(2, written[0]);
    }
    private static void assertLegacyRim() {
        var atlas = terrain();
        var geom = atlas.geometry();
        var style = RingWallStyle.LEGACY;
        int[] palette = new int[100];
        java.util.Arrays.setAll(palette, i -> i);
        RingWallTexture.writeRows(atlas, style, 0, -64, 133, 264, 256, palette, () -> false,
                (level, y, pixels, start) -> {
                    if (level != 0) return;
                    int strip = y / 256, depth = strip < 2 ? style.thicknessBlocks() - 1 : 0;
                    int z = strip % 2 == 0 ? geom.minWidthZ() + depth : geom.maxWidthZ() - depth;
                    int worldY = -64 + (int)(((y % 256) + 0.5) * 197 / 256);
                    for (int col = 0; col < 264; col++) {
                        int x = (int)((col + 0.5) * geom.circumferenceBlocks() / 264);
                        assertEquals(RingWallPattern.legacyMaterialRoll(x, worldY, z), pixels[start + col] & 255);
                    }
                });
    }
}

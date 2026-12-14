package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RingSurfaceLodTest {

    @Test
    void vanillaMyceliumUsesTextureRepresentativeRatherThanSaturatedMapPurple() {
        assertEquals(0x6F6365, RingSurfaceLod.VANILLA_MYCELIUM_TOP_RGB);
        assertNotEquals(0x7F3FB2, RingSurfaceLod.VANILLA_MYCELIUM_TOP_RGB);
    }
    @Test
    void textureLuminanceDarkensBiomeTintWithoutChangingHue() {
        assertEquals(0x406020,
                RingSurfaceLod.applyTextureLuminance(0x80C040, 0.5));
    }

    @Test
    void rejectsInvalidTextureLuminance() {
        assertThrows(IllegalArgumentException.class,
                () -> RingSurfaceLod.applyTextureLuminance(0x80C040, Double.NaN));
        assertThrows(IllegalArgumentException.class,
                () -> RingSurfaceLod.applyTextureLuminance(0x80C040, -0.1));
    }

    @Test
    void dedicatedServerZeroTintFallsBackToNonBlackMapColour() {
        assertEquals(0x40591C,
                RingSurfaceLod.applyTextureLuminanceWithMapFallback(
                        0x000000, 0x7FB238, 0.5));
    }

    @Test
    void loadedBiomeTintWinsOverMapFallback() {
        assertEquals(0x406020,
                RingSurfaceLod.applyTextureLuminanceWithMapFallback(
                        0x80C040, 0x7FB238, 0.5));
    }

    @Test
    void flatSurfacePreservesItsMapColour() {
        assertEquals(0x4080C0, RingSurfaceLod.shadeSurfaceColor(
                0x4080C0, 64.0, 64.0, 64.0, 64.0, 64.0, 1.0, 1.0));
    }

    @Test
    void steepReliefDarkensWithoutChangingHueOrdering() {
        int shaded = RingSurfaceLod.shadeSurfaceColor(
                0x80C040, 64.0, 32.0, 96.0, 32.0, 96.0, 8.0, 8.0);
        assertTrue((shaded >> 16 & 0xFF) < 0x80);
        assertTrue((shaded >> 8 & 0xFF) < 0xC0);
        assertTrue((shaded & 0xFF) < 0x40);
        assertTrue((shaded >> 8 & 0xFF) > (shaded >> 16 & 0xFF));
    }

    @Test
    void mipFilterWrapsCircumferenceAndClampsWidth() {
        int[] source = {
                0xFF000000, 0xFF200000, 0xFF400000, 0xFF600000,
                0xFF000020, 0xFF200020, 0xFF400020, 0xFF600020
        };
        int[] mip = RingSurfaceLod.buildNextMipArgb(source, 4, 2);

        assertEquals(2, mip.length);
        assertEquals(0xFF100010, mip[0]);
        assertEquals(0xFF500010, mip[1]);
    }

    @Test
    void wallMipChainKeepsFourFacesSeparateDownToOneRowEach() {
        int width = 16;
        int rowsPerFace = 8;
        int[] colors = {0xFFAA1100, 0xFF22BB00, 0xFF0033CC, 0xFFDDEEFF};
        int[] pixels = new int[width * rowsPerFace * 4];
        for (int face = 0; face < 4; face++) {
            java.util.Arrays.fill(pixels, face * width * rowsPerFace,
                    (face + 1) * width * rowsPerFace, colors[face]);
        }
        while (rowsPerFace > 1) {
            pixels = RingSurfaceLod.buildNextMipArgb(pixels, width, rowsPerFace * 4);
            width = Math.max(1, width >> 1);
            rowsPerFace >>= 1;
            for (int face = 0; face < 4; face++) {
                for (int pixel = face * width * rowsPerFace;
                     pixel < (face + 1) * width * rowsPerFace; pixel++) {
                    assertEquals(colors[face], pixels[pixel]);
                }
            }
        }
    }

    @Test
    void oddMipIncludesTheLastRowAndSharesTheMiddleColumnByArea() {
        // 5 -> 2 splits the middle column equally and includes the entire final column.
        int[] terrain = {0, 0, 0xff640000, 0, 0xff000064};
        assertArrayEquals(new int[]{0x33140000, 0x99140028},
                RingSurfaceLod.buildNextMipRgbLight(terrain, 5, 1));
        assertArrayEquals(new int[]{0x33640000, 0x99210043},
                RingSurfaceLod.buildNextMipArgb(terrain, 5, 1));
        int[] corner = new int[9];
        corner[8] = 0xffaabbcc;
        assertArrayEquals(new int[]{0x1c131517}, RingSurfaceLod.buildNextMipRgbLight(corner, 3, 3));
        assertArrayEquals(new int[]{0x1caabbcc}, RingSurfaceLod.buildNextMipArgb(corner, 3, 3));
    }

    @Test
    void onePixelMipRemainsStable() {
        assertEquals(0xFFA0B0C0,
                RingSurfaceLod.buildNextMipArgb(new int[]{0xFFA0B0C0}, 1, 1)[0]);
    }

    @Test
    void rejectsMalformedMipInput() {
        assertThrows(IllegalArgumentException.class,
                () -> RingSurfaceLod.buildNextMipArgb(new int[3], 2, 2));
    }

    @Test
    void missingSurfaceSamplesRemainTransparent() {
        assertEquals(0, RingSurfaceLod.surfaceArgb(-1, 0.0));
        assertEquals(0xFF336699, RingSurfaceLod.surfaceArgb(0x336699, 1.0));
        assertEquals(0x80336699, RingSurfaceLod.surfaceArgb(0x336699, 0.5));
    }

    @Test
    void transparentMipCellsDoNotDarkenKnownTerrain() {
        int[] source = {
                0xFF4080C0, 0,
                0, 0
        };

        assertEquals(0x404080C0,
                RingSurfaceLod.buildNextMipArgb(source, 2, 2)[0]);
    }

    @Test
    void packedMipAveragesEveryChannelIndependentlyAtRoundingAndCarryBoundaries() {
        int[] pixels = new java.util.Random(0x67d3L).ints(4 * 4096).toArray();
        for (int i = 0; i < 16; i++) {
            pixels[i] = pixels[pixels.length / 2 + i] = switch (i / 4) {
                case 0 -> 0xffffffff;
                case 1 -> 0x00ff00ff;
                case 2 -> 0xff00ff00;
                default -> i % 2;
            };
        }
        int width = pixels.length / 2;
        int[] expected = new int[width / 2];
        for (int x = 0; x < width; x += 2) {
            for (int shift = 0; shift <= 24; shift += 8) {
                int sum = (pixels[x] >>> shift & 255) + (pixels[x + 1] >>> shift & 255)
                        + (pixels[width + x] >>> shift & 255) + (pixels[width + x + 1] >>> shift & 255);
                expected[x / 2] |= ((sum + 2) / 4) << shift;
            }
        }
        assertArrayEquals(expected, RingSurfaceLod.buildNextMipRgbLight(pixels, width, 2));
        int[] wall = new int[expected.length];
        RingSurfaceLod.downsampleOpaquePair(pixels, wall, 0);
        assertArrayEquals(expected, wall);
    }

    @Test
    void lightMipDoesNotUseIlluminationAsTerrainOpacity() {
        int[] source = {
                0xFF804020, 0x00604020,
                0x00402010, 0x00200000
        };

        // RGB averages all four terrain cells even though only one is lit;
        // alpha independently averages the block-light intensity.
        assertEquals(0x40502814,
                RingSurfaceLod.buildNextMipRgbLight(source, 2, 2)[0]);
    }
}

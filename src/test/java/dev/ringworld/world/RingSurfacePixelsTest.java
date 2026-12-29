package dev.ringworld.world;

import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingSurfacePixelsTest {
    private static double clampDouble(double v, double lo, double hi) { return Math.min(hi, Math.max(lo, v)); }
    @Test
    void dryFlowerSwatchesResolveBeforeAveragingWithoutChangingTheAtlasOrLight() {
        var source = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        int flower = MapColor.PLANT.col;
        int expected = RingSurfaceLod.applyTextureLuminance(MapColor.GRASS.col, 147.0 / 255);
        source.putCell(0, 0, 64, flower, 11, flower, 0, 0x1234);
        source.putCell(1, 0, 64, 0x338833, 11);
        long key = source.contentFingerprint();
        assertEquals(0xBB000000 | expected, source.surfaceTexel(0, 0));
        assertEquals(0xBB000000 | expected, RingSurfacePixels.build(source, source, 1024, 128, null)[0]);
        int mean = ((expected + 0x338833 - ((expected ^ 0x338833) & 0x010101)) >>> 1);
        assertEquals(0xBB000000 | mean, RingSurfaceLod.detailTexel(source, 0, 0, 512, 128, 0, true));
        assertEquals(flower, source.cellColor(0, 0));
        assertEquals(0x1234, source.cellLayer(0, 0));
        assertEquals(key, source.contentFingerprint());
        assertEquals(flower + 1, RingSurfaceLod.displayColor(flower + 1, 0));
        assertEquals(RingWaterColor.tint(flower, 0.5), RingSurfaceLod.displayColor(flower, 0.5));
    }

    private static RingTerrainAtlas terrain() {
        return terrain(1024);
    }

    private static RingTerrainAtlas terrain(int circumference) {
        var a = new RingTerrainAtlas(new RingGeometry(128, circumference), 17, 1);
        for (int z = 0; z < a.rows(); z++) {
            for (int x = 0; x < a.columns(); x++) {
                int rgb = (x * 3137 + z * 1234) & 0xFFFFFF;
                a.putCell(x, z, (x * 43 + z * 19) % 205 - 52, rgb, x & 15, rgb, z & 15, 0x1234);
            }
        }
        return a;
    }

    @Test
    void fullResolutionMatchesBilinearReferenceIncludingSeamAndRims() {
        RingTerrainAtlas source = terrain();
        for (RingTerrainAtlas grid : new RingTerrainAtlas[]{source, RingLodQuality.MEDIUM.displaySnapshot(source)}) {
            int[] pixels = RingSurfacePixels.build(grid, source, 1024, 128, null);
            for (int z : new int[]{0, 1, 2, 63, 64, 126, 127}) {
                for (int x = 0; x < 1024; x++) {
                    var color = source.sample(x + 0.5, z - 63.5);
                    double u = x + 0.5, v = z - 63.5;
                    int rgb = RingWaterColor.tint(color.color(), color.waterCoverage());
                    int shaded = RingSurfaceLod.shadeSurfaceColor(rgb, grid.sample(u, v).height(),
                            grid.sample(u - 1, v).height(), grid.sample(u + 1, v).height(),
                            grid.sample(u, Math.max(-63.5, v - 1)).height(),
                            grid.sample(u, Math.min(63.5, v + 1)).height(), 1, 1);
                    shaded = crownReference(source, x, z, 1024, shaded);
                    assertEquals(((x & 15) * 17 << 24) | shaded, pixels[z * 1024 + x]);
                }
            }
        }
    }

    @Test
    void rowWindowMatchesIndependentNeighbourSamplesEvenOnTinyAndOddTextures() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 31, 1);
        for (int z = 0; z < a.rows(); z++)
            for (int x = 0; x < a.columns(); x++)
                a.putCell(x, z, (x * 19 + z * z) % 119, 0xC06030, 7);
        int width = 131;
        for (int height : new int[]{1, 2, 3, 5, 37, 127}) {
            int[] pixels = RingSurfacePixels.build(a, a, width, height, null);
            double dx = 1024.0 / width, dz = 128.0 / height;
            for (int z = 0; z < height; z++) for (int x = 0; x < width; x++) {
                double u = (x + 0.5) * dx, v = -64 + (z + 0.5) * dz;
                int expected = RingSurfaceLod.shadeSurfaceColor(0xC06030,
                        (float)a.sample(u, v).height(),
                        (float)a.sample(u - dx, v).height(), (float)a.sample(u + dx, v).height(),
                        (float)a.sample(u, z == 0 ? v : v - dz).height(),
                        (float)a.sample(u, z + 1 == height ? v : v + dz).height(), dx, dz);
                assertEquals(0x77000000 | expected, pixels[z * width + x]);
            }
        }
    }

    // Independently visit every source block, without paired anchors or
    // packed multiplies. These fixtures have one source row per output row.
    private static int crownReference(RingTerrainAtlas a, int x, int z, int width, int rgb) {
        int left = x * a.columns() / width;
        int right = (x + 1) * a.columns() / width;
        int sum = 0;
        for (int col = left; col < right; col++) {
            int anchor = col / 2 * 2 + 1, row = z / 2 * 2 + 1;
            int layer = a.cellLayer(anchor, row);
            if (layer >= 32768 || a.cellWaterCoverage(col, z) > 0) return rgb;
            if (layer == 0) continue;
            int y = a.cellHeight(col, z), top = a.cellHeight(anchor, row);
            if (y > top + 2) continue;
            int occlusion = 0;
            for (int h : new int[]{a.cellHeight(col - 1, z), a.cellHeight(col + 1, z),
                    a.cellHeight(col, Math.max(0, z - 1)), a.cellHeight(col, Math.min(a.rows() - 1, z + 1))}) {
                occlusion += Math.max(0, Math.min(4, h - y));
            }
            sum += Math.min(161, 79 + occlusion * 9 + Math.max(0, Math.min(6, top - y)) * 6);
        }
        int strength = sum / (right - left);
        return RingSurfaceLod.applyTextureLuminance(rgb, 1.0 - strength / 256.0);
    }

    @Test
    void savedCrownsShadeTheirFootprintAndKeepLampDeckAndMixedWaterIntact() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        for (int z = 0; z < a.rows(); z++)
            for (int x = 0; x < a.columns(); x++) a.putCell(x, z, 64, 0x4080C0, 7);
        int color = 0x774080C0;
        int layer = (3 << 5) | 4;
        a.putCell(1, 1, 64, 0x4080C0, 7, 0x4080C0, 0, layer);
        a.putCell(5, 1, 64, 0x4080C0, 7, 0x4080C0, 0, 0x8000 | layer);
        int[] high = RingSurfacePixels.build(a, a, 1024, 128, null);
        assertEquals(0x77000000 | RingSurfaceLod.applyTextureLuminance(color, 177.0 / 256), high[0]);
        assertEquals(high[0], high[1025]);
        for (int x : new int[]{2, 4, 5, 1023}) assertEquals(color, high[x]);
        var medium = RingLodQuality.MEDIUM.displaySnapshot(a);
        int[] collapsed = RingSurfacePixels.build(medium, a, 1024, 128, null);
        assertEquals(high[0], collapsed[0]);
        assertEquals(color, collapsed[5]);
        assertEquals(high[0], RingSurfacePixels.build(medium, a, 512, 128, null)[0]);
        a.putCell(3, 0, 64, 0x234567, 7, 0x234567, 15);
        var low = RingLodQuality.LOW.displaySnapshot(a);
        int[] strip = RingSurfacePixels.build(low, a, 256, 128, null);
        assertEquals(RingSurfaceLod.detailTexel(a, 0, 0, 256, 128, 0, true), strip[0]);
        assertEquals(0x77, strip[256] >>> 24);
        assertEquals(0x77000000 | RingSurfaceLod.applyTextureLuminance(color, 217.0 / 256), strip[256]);
        assertEquals(color, strip[257]);
        assertEquals(color, a.surfaceTexel(0, 0));
    }

    @Test
    void boundedTerrainShadingMatchesRoundedReferenceAcrossChannelAndReliefExtremes() {
        for (int channel = 0; channel < 256; channel++) {
            int rgb = channel << 16 | (255 - channel) << 8 | (channel ^ 0x55);
            for (int d = -48; d <= 48; d++) {
                double left = 64 + d * 1.25, right = 64 - d * 0.5;
                double lower = 64 - d, upper = 64 - d * 1.5;
                double gx = (right - left) / 2.0, gz = (upper - lower) / 2.0;
                double normal = 1.0 / Math.sqrt(1.0 + gx * gx + gz * gz);
                double relief = clampDouble((64 - (left + right + lower + upper) * 0.25) / 12.0, -1.0, 1.0);
                double factor = clampDouble(0.82 + 0.18 * normal + 0.045 * relief, 0.72, 1.04);
                assertEquals(RingSurfaceLod.applyTextureLuminance(rgb, factor),
                        RingSurfaceLod.shadeSurfaceColor(rgb, 64, left, right, lower, upper, 1, 1));
            }
        }
    }

    @Test
    void missingSamplesKeepPreviewAndNeverInheritOpaqueAlphaAsLight() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        var preview = new RingTerrainPreview(17, 1, 1, new int[]{0x124891}, new short[]{64});
        a.putCell(0, 0, 64, 0x445566, 11, 0x445566, 15);
        int[] pixels = RingSurfacePixels.build(a, a, 1024, 128, preview);
        assertEquals(0xBB000000 | RingWaterColor.tint(0x445566, 1.0), pixels[0]);
        assertEquals(0x124891, pixels[1]);
        assertEquals(0x124891, pixels[1023]);
    }

    @Test
    void scaledTextureKeepsFractionalLightAndSingleColumnMips() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        a.putCell(0, 0, 64, 0x888888, 0);
        a.putCell(1, 0, 64, 0x888888, 15);
        int[] pixels = RingSurfacePixels.build(a, a, 512, 128, null);
        assertEquals(128, pixels[0] >>> 24);
        assertEquals(0, pixels[1] >>> 24);
        assertEquals(0x80808080, RingSurfaceLod.buildNextMipRgbLight(new int[]{0, -1}, 1, 2)[0]);
    }

    @Test
    void mediumStripsMatchGeneralSamplerAtRimsAndWrap() {
        var source = terrain(1040);
        var display = RingLodQuality.MEDIUM.displaySnapshot(source);
        for (int span : new int[]{2, 4, 5, 8}) {
            int width = source.columns() / span;
            int[] pixels = RingSurfacePixels.build(display, source, width, 128, null);
            for (int z : new int[]{0, 1, 2, 63, 64, 126, 127}) {
                for (int x = 0; x < width; x++) {
                    double u = (x + 0.5) * span, v = z - 63.5;
                    int texel = RingSurfaceLod.detailTexel(source, x, z, width, 128, 0, true);
                    int shaded = RingSurfaceLod.shadeSurfaceColor(texel & 0xFFFFFF,
                            display.sample(u, v).height(),
                            display.sample(u - span, v).height(), display.sample(u + span, v).height(),
                            display.sample(u, Math.max(-63.5, v - 1)).height(),
                            display.sample(u, Math.min(63.5, v + 1)).height(), span, 1);
                    int expected = crownReference(source, x, z, width, shaded);
                    assertEquals((texel & 0xFF000000) | expected, pixels[z * width + x]);
                }
            }
        }
    }

    @Test
    void lowResolvesRealShoreColourAndReliefAcrossWrapAndBothRims() {
        var source = terrain();
        var display = RingLodQuality.LOW.displaySnapshot(source);
        for (int width : new int[]{1024, 512, 256, 128, 64, 32, 16, 8, 4, 2, 237}) {
            int[] pixels = RingSurfacePixels.build(display, source, width, 128, null);
            double dx = 1024.0 / width;
            for (int z : new int[]{0, 1, 63, 64, 126, 127}) {
                for (int x = 0; x < width; x++) {
                    double u = (x + 0.5) * dx, v = z - 63.5;
                    int texel = RingSurfaceLod.detailTexel(source, x, z, width, 128, 0, true);
                    int shaded = RingSurfaceLod.shadeSurfaceColor(texel & 0xFFFFFF,
                            (float)source.sample(u, v).height(),
                            (float)source.sample(u - dx, v).height(), (float)source.sample(u + dx, v).height(),
                            (float)source.sample(u, Math.max(-63.5, v - 1)).height(),
                            (float)source.sample(u, Math.min(63.5, v + 1)).height(), dx, 1);
                    int expected = crownReference(source, x, z, width, shaded);
                    assertEquals((texel & 0xFF000000) | expected, pixels[z * width + x]);
                }
            }
        }
        assertEquals(8, display.sampleStep());
    }

    @Test
    void lowRetainsOneLampAndOneWetBlockOutsideTheCoarseAnchor() {
        var source = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        for (int z = 0; z < source.rows(); z++) {
            for (int x = 0; x < source.columns(); x++) source.putCell(x, z, 64, 0x404040, 0);
        }
        source.putCell(1023, 0, 64, 0x223377, 15, 0x223377, 15);
        var display = RingLodQuality.LOW.displaySnapshot(source);
        int[] pixels = RingSurfacePixels.build(display, source, 256, 128, null);
        int wet = RingWaterColor.tint(0x223377, 1.0);
        int average = (0x303030 + ((wet & 0xFCFCFC) >>> 2));
        assertEquals((159 << 24) | average, pixels[255]);
        assertEquals(0x404040, pixels[254]);
        assertEquals(0x404040, pixels[0]);
    }

    @Test
    void missingEitherHalfOfAPairPreservesItsFootprintAndSeedColour() {
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
        var preview = new RingTerrainPreview(17, 1, 1, new int[]{0x124891}, new short[]{64});
        for (int i = 0; i < 256; i++) {
            if ((i & 1) != 0) a.putCell(2 * i, 0, 64, 0x847777, i & 15, 0, i >> 4);
            if ((i & 2) != 0) a.putCell(2 * i + 1, 0, 64, 0x654321, i >> 4, 0, i & 15);
        }
        var pixels = RingSurfacePixels.build(a, a, 512, 128, preview);
        for (int i = 0; i < 256; i++) {
            var sample = a.sample(i * 2 + 1, -63.5);
            int alpha = (int)Math.round(sample.blockLight() * 255.0 / 15.0);
            int rgb = (i & 2) == 0 ? 0x124891 : 0x654321;
            assertEquals(alpha << 24 | RingWaterColor.tint(rgb, sample.waterCoverage()), pixels[i]);
        }
    }
}

package dev.ringworld.world;

import net.minecraft.world.level.material.MapColor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingSurfacePixelsTest {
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
        var a = new RingTerrainAtlas(new RingGeometry(128, 1024), 17, 1);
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
                    assertEquals(((x & 15) * 17 << 24) | shaded, pixels[z * 1024 + x]);
                }
            }
        }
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
                double relief = Math.clamp((64 - (left + right + lower + upper) * 0.25) / 12.0, -1.0, 1.0);
                double factor = Math.clamp(0.82 + 0.18 * normal + 0.045 * relief, 0.72, 1.04);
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
    void pairedColumnsMatchGeneralSamplerAtRimsAndWrap() {
        var source = terrain();
        var display = RingLodQuality.MEDIUM.displaySnapshot(source);
        int[] pixels = RingSurfacePixels.build(display, source, 512, 128, null);
        for (int z : new int[]{0, 1, 2, 63, 64, 126, 127}) {
            for (int x = 0; x < 512; x++) {
                double u = x * 2 + 1, v = z - 63.5;
                int texel = RingSurfaceLod.detailTexel(source, x, z, 512, 128, 0, true);
                int shaded = RingSurfaceLod.shadeSurfaceColor(texel & 0xFFFFFF,
                        display.sample(u, v).height(),
                        display.sample(u - 2, v).height(), display.sample(u + 2, v).height(),
                        display.sample(u, Math.max(-63.5, v - 1)).height(),
                        display.sample(u, Math.min(63.5, v + 1)).height(), 2, 1);
                assertEquals((texel & 0xFF000000) | shaded, pixels[z * 512 + x]);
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
                    assertEquals((texel & 0xFF000000) | shaded, pixels[z * width + x]);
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

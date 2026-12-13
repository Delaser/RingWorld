package dev.ringworld.world;

/** CPU surface builder shared by all GPU adapters. Alpha holds exposed light, never opacity. */
public final class RingSurfacePixels {
    private RingSurfacePixels() {}

    public static int[] build(RingTerrainAtlas atlas, RingTerrainAtlas source,
                              int width, int height, RingTerrainPreview preview) {
        RingGeometry geometry = atlas.geometry();
        double dx = (double)geometry.circumferenceBlocks() / width;
        double dz = (double)geometry.widthBlocks() / height;
        boolean complete = atlas.isComplete();
        RingSurfacePlaceholder.Surface placeholder = complete ? null
                : RingSurfacePlaceholder.resolve(atlas, width, height, preview);
        int[] pixels = complete ? new int[Math.multiplyExact(width, height)] : placeholder.argb();
        float[] heights = complete ? new float[pixels.length] : placeholder.heights();

        // One source block per texel. At Medium the coarse height grid is still
        // interpolated, but its RGB, water and light would all be overwritten.
        boolean medium = source != atlas && atlas.sampleStep() == RingLodQuality.MEDIUM.sampleStep();
        boolean aligned = source.sampleStep() == 1 && width == source.columns() && height == source.rows();
        if (!complete && aligned && source == atlas) {
            for (int i = 0; i < pixels.length; i++) {
                pixels[i] = source.surfaceTexel(i, pixels[i]);
            }
        } else if (complete && aligned && (source == atlas || medium)) {
            for (int row = 0; row < height; row++) {
                for (int col = 0; col < width; col++) {
                    int i = row * width + col;
                    heights[i] = medium ? mediumHeight(atlas, col, row) : source.cellHeight(col, row);
                    pixels[i] = source.surfaceTexel(i, 0);
                }
            }
        } else {
            for (int row = 0; row < height; row++) {
                double z = geometry.minWidthZ() + (row + 0.5) * dz;
                for (int col = 0; col < width; col++) {
                    int i = row * width + col;
                    RingTerrainAtlas.SurfaceSample sample = atlas.sample((col + 0.5) * dx, z);
                    if (complete) heights[i] = (float)sample.height();
                    int rgb = RingWaterColor.tint(complete ? sample.color() : pixels[i], sample.waterCoverage());
                    if (complete && source != atlas) {
                        boolean material = medium || (sample.waterCoverage() > 0 && sample.waterCoverage() < 1);
                        pixels[i] = RingSurfaceLod.detailTexel(source, col, row, width, height, rgb, material);
                    } else {
                        int light = Math.clamp(Math.round(sample.blockLight() * 255.0 / 15.0), 0, 255);
                        pixels[i] = light << 24 | rgb;
                    }
                }
            }
        }
        // Shading reads only neighbouring heights, so light can stay in the
        // high byte throughout. No second full-size light buffer is needed.
        for (int row = 0; row < height; row++) {
            int start = row * width;
            int lower = Math.max(0, row - 1) * width;
            int upper = Math.min(height - 1, row + 1) * width;
            for (int col = 0; col < width; col++) {
                int i = start + col;
                float center = heights[i];
                int shaded = RingSurfaceLod.shadeSurfaceColor(pixels[i] & 0xFFFFFF, center,
                        heightOr(heights, col == 0 ? start + width - 1 : i - 1, center),
                        heightOr(heights, col + 1 == width ? start : i + 1, center),
                        heightOr(heights, lower + col, center),
                        heightOr(heights, upper + col, center), dx, dz);
                pixels[i] = (pixels[i] & 0xFF000000) | shaded;
            }
        }
        return pixels;
    }

    // Medium samples are centred at 1.5, 3.5, ... . Odd blocks land on a
    // sample, even blocks halfway between it and its predecessor. Heights
    // are shorts, so even the four-way average is exact in a float.
    private static float mediumHeight(RingTerrainAtlas atlas, int x, int z) {
        int col = x >> 1;
        int row = z >> 1;
        int sum = atlas.cellHeight(col, row);
        boolean betweenX = (x & 1) == 0;
        if (betweenX) sum += atlas.cellHeight(col - 1, row);
        if (z == 0 || (z & 1) != 0) return betweenX ? sum * 0.5f : sum;
        sum += atlas.cellHeight(col, row - 1);
        if (betweenX) sum += atlas.cellHeight(col - 1, row - 1);
        return sum * (betweenX ? 0.25f : 0.5f);
    }

    private static float heightOr(float[] heights, int index, float fallback) {
        return Float.isFinite(heights[index]) ? heights[index] : fallback;
    }
}

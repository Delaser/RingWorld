package dev.ringworld.world;

import java.util.BitSet;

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

    // A one-block source drives colour, water and light directly. High needs
    // the four adjacent heights for slope. A Medium anchor also affects its
    // immediate interpolation neighbours. Include one extra block to cover a
    // change on the even half of a coarse footprint. X wraps and Z clamps.
    static BitSet affected(BitSet changes, int width, int height, boolean medium) {
        var result = new BitSet();
        int radius = medium ? 3 : 1;
        for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1)) {
            int x = i % width, z = i / width;
            for (int y = Math.max(0, z - radius); y <= Math.min(height - 1, z + radius); y++) {
                int start = y * width;
                int left = x - radius;
                int right = x + radius + 1;
                result.set(start + Math.max(0, left), start + Math.min(width, right));
                if (left < 0) result.set(start + width + left, start + width);
                if (right > width) result.set(start, start + right - width);
            }
        }
        return result;
    }

    static int[] refresh(RingTerrainAtlas atlas, RingTerrainAtlas source, int[] previous,
                         BitSet affected, RingTerrainPreview preview) {
        if (affected.isEmpty()) return previous;
        int[] pixels = previous.clone();
        int width = source.columns(), height = source.rows();
        boolean medium = source != atlas;
        boolean partial = !source.isComplete();
        for (int i = affected.nextSetBit(0); i >= 0; i = affected.nextSetBit(i + 1)) {
            int x = i % width, z = i / width;
            int fallback = 0;
            if (partial && !source.hasCell(x, z)) {
                fallback = preview == null ? RingSurfacePlaceholder.NEUTRAL_GREY
                        : preview.sampleColor(x, z, width, height);
            }
            int pixel = source.surfaceTexel(i, fallback);
            int shaded = RingSurfaceLod.shadeSurfaceColor(pixel & 0xFFFFFF,
                    height(atlas, medium, preview, x, z),
                    height(atlas, medium, preview, x == 0 ? width - 1 : x - 1, z),
                    height(atlas, medium, preview, x + 1 == width ? 0 : x + 1, z),
                    height(atlas, medium, preview, x, Math.max(0, z - 1)),
                    height(atlas, medium, preview, x, Math.min(height - 1, z + 1)), 1.0, 1.0);
            pixels[i] = (pixel & 0xFF000000) | shaded;
        }
        return pixels;
    }

    private static float height(RingTerrainAtlas atlas, boolean medium, RingTerrainPreview preview, int x, int z) {
        if (medium) return mediumHeight(atlas, x, z);
        if (preview != null && !atlas.hasCell(x, z)) {
            return preview.sampleHeight(x, z, atlas.columns(), atlas.rows());
        }
        // Absent cells without a seed preview use the neutral surface height.
        return atlas.cellHeight(x, z);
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

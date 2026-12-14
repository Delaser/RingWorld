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
        boolean pairs = source.sampleStep() == 1 && source.columns() == 2L * width && source.rows() == height;
        if (pairs && (complete ? medium : source == atlas)) {
            // The Large preset on Medium fits two source blocks in the long
            // direction of each texel, with no scaling across the width.
            for (int row = 0; row < height; row++) {
                for (int col = 0; col < width; col++) {
                    int i = row * width + col;
                    if (complete) heights[i] = pairHeight(atlas, col, row);
                    pixels[i] = complete ? pairTexel(source, i) : partialPair(source, col, row, pixels[i]);
                }
            }
        } else if (!complete && aligned && source == atlas) {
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
                    int rgb = RingSurfaceLod.displayColor(complete ? sample.color() : pixels[i], sample.waterCoverage());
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
    static BitSet affected(BitSet changes, int width, int height, boolean medium, boolean pairs) {
        var result = new BitSet();
        int radius = medium ? 3 : 1;
        for (int i = changes.nextSetBit(0); i >= 0; i = changes.nextSetBit(i + 1)) {
            int index = pairs ? i / 2 : i;
            int x = index % width, z = index / width;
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
                         BitSet affected, RingTerrainPreview preview, boolean pairs) {
        if (affected.isEmpty()) return previous;
        int[] pixels = previous.clone();
        int width = pairs ? source.columns() / 2 : source.columns(), height = source.rows();
        boolean medium = source != atlas;
        boolean partial = !source.isComplete();
        for (int i = affected.nextSetBit(0); i >= 0; i = affected.nextSetBit(i + 1)) {
            int x = i % width, z = i / width;
            int pixel;
            if (partial) {
                int col = pairs ? 2 * x + 1 : x;
                int rgb = source.cellColor(col, z);
                if (rgb < 0) rgb = preview == null ? RingSurfacePlaceholder.NEUTRAL_GREY
                        : preview.sampleColor(x, z, width, height);
                pixel = pairs ? partialPair(source, x, z, rgb) : source.surfaceTexel(i, rgb);
            } else {
                pixel = pairs ? pairTexel(source, i) : source.surfaceTexel(i, 0);
            }
            int shaded = RingSurfaceLod.shadeSurfaceColor(pixel & 0xFFFFFF,
                    height(atlas, medium, preview, pairs, x, z),
                    height(atlas, medium, preview, pairs, x == 0 ? width - 1 : x - 1, z),
                    height(atlas, medium, preview, pairs, x + 1 == width ? 0 : x + 1, z),
                    height(atlas, medium, preview, pairs, x, Math.max(0, z - 1)),
                    height(atlas, medium, preview, pairs, x, Math.min(height - 1, z + 1)), pairs ? 2.0 : 1.0, 1.0);
            pixels[i] = (pixel & 0xFF000000) | shaded;
        }
        return pixels;
    }

    private static float height(RingTerrainAtlas atlas, boolean medium, RingTerrainPreview preview,
                                boolean pairs, int x, int z) {
        if (medium) return pairs ? pairHeight(atlas, x, z) : mediumHeight(atlas, x, z);
        int column = pairs ? 2 * x + 1 : x;
        if (preview != null && !atlas.hasCell(column, z)) {
            return preview.sampleHeight(x, z, pairs ? atlas.columns() / 2 : atlas.columns(), atlas.rows());
        }
        // Absent cells without a seed preview use the neutral surface height.
        return atlas.cellHeight(column, z);
    }

    // The pair centre is 0.25 sample intervals left of the Medium
    // anchor. Across the width retain the ordinary half-step interpolation.
    private static float pairHeight(RingTerrainAtlas atlas, int x, int z) {
        int row = z >> 1;
        int sum = 3 * atlas.cellHeight(x, row) + atlas.cellHeight(x - 1, row);
        if (z == 0 || (z & 1) != 0) return sum * 0.25f;
        sum += 3 * atlas.cellHeight(x, row - 1) + atlas.cellHeight(x - 1, row - 1);
        return sum * 0.125f;
    }

    private static int pairTexel(RingTerrainAtlas source, int index) {
        int a = source.surfaceTexel(2 * index, 0);
        int b = source.surfaceTexel(2 * index + 1, 0);
        // Floor the RGB channel means independently. For light, round
        // halfway between the peak and the mean, as in detailTexel.
        int rgb = (a & b & 0xFFFFFF) + (((a ^ b) & 0xFEFEFE) >>> 1);
        int left = a >>> 24, right = b >>> 24;
        int alpha = (2 * Math.max(left, right) + left + right + 2) / 4;
        return alpha << 24 | rgb;
    }

    // The placeholder selects the right block for colour and height. The
    // bilinear water and light sample ignores missing contributors on either side.
    private static int partialPair(RingTerrainAtlas source, int x, int z, int rgb) {
        int left = 2 * x, right = left + 1;
        int count = (source.hasCell(left, z) ? 1 : 0) + (source.hasCell(right, z) ? 1 : 0);
        if (count == 0) return rgb & 0xFFFFFF;
        int light = source.cellBlockLight(left, z) + source.cellBlockLight(right, z);
        double water = source.cellWaterCoverage(left, z) / 15.0 + source.cellWaterCoverage(right, z) / 15.0;
        int alpha = (17 * light + count / 2) / count;
        return alpha << 24 | RingSurfaceLod.displayColor(rgb, water / count);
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

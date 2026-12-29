package dev.ringworld.world;

import java.util.BitSet;

/** CPU surface builder shared by all GPU adapters. Alpha holds exposed light, never opacity. */
public final class RingSurfacePixels {
    private RingSurfacePixels() {}

    // Low keeps its eight-block mesh. Resolve texture relief from the same
    // footprint as the material so that a single anchor can't smear across a shore.
    static boolean sourceRelief(RingTerrainAtlas atlas, RingTerrainAtlas source) {
        return atlas.isComplete() && atlas.sampleStep() == RingLodQuality.LOW.sampleStep()
                && source.sampleStep() < atlas.sampleStep();
    }

    public static int[] build(RingTerrainAtlas atlas, RingTerrainAtlas source,
                              int width, int height, RingTerrainPreview preview) {
        return build(atlas, source, width, height, preview, null);
    }

    static int[] build(RingTerrainAtlas atlas, RingTerrainAtlas source, int width, int height,
                       RingTerrainPreview preview, RingSurfacePlaceholder.Surface scratch) {
        RingGeometry geometry = atlas.geometry();
        double dx = (double)geometry.circumferenceBlocks() / width;
        double dz = (double)geometry.widthBlocks() / height;
        boolean complete = atlas.isComplete();
        RingSurfacePlaceholder.Surface placeholder = complete ? null
                : RingSurfacePlaceholder.resolve(atlas, width, height, preview, scratch);
        int[] pixels = complete ? new int[Math.multiplyExact(width, height)] : placeholder.argb();
        // A complete image only needs the row being shaded and its two neighbours.
        // Partial images already own the full, gap-filled height field.
        float[] heights = complete ? new float[Math.min(3, height) * width] : placeholder.heights();
        boolean medium = source != atlas && atlas.sampleStep() == RingLodQuality.MEDIUM.sampleStep();
        boolean aligned = source.sampleStep() == 1 && width == source.columns() && height == source.rows();
        boolean pairs = source.sampleStep() == 1 && source.columns() == 2L * width && source.rows() == height;
        boolean relief = sourceRelief(atlas, source);
        // Filter every block in the strip, keeping isolated lamps and wet
        // blocks. Medium retains its own height anchors at the same centre.
        boolean mediumStrip = complete && medium && !aligned && !pairs;
        int span = (relief || mediumStrip || reducedSource(atlas, source, width, height))
                && source.sampleStep() == 1 && source.rows() == height && source.columns() % width == 0
                ? source.columns() / width : 0;
        int shift = span <= 256 && Integer.bitCount(span) == 1 ? Integer.numberOfTrailingZeros(span) : -1;
        var crown = CrownShade.create(atlas, source, width, height);
        for (int row = 0; row < height; row++) {
            int start = row * width;
            int base = complete ? row % 3 * width : start;
            if (span > 0) {
                // At integral scale the texel centre falls on one block or
                // exactly halfway between two. No four-tap material sample needed.
                for (int col = 0; col < width; col++) {
                    int i = start + col;
                    int left = col * span, mid = left + span / 2;
                    float h = mediumStrip ? mediumHeight(atlas, mid, row) : source.cellHeight(mid, row);
                    if ((span & 1) == 0) {
                        float other = mediumStrip ? mediumHeight(atlas, mid - 1, row) : source.cellHeight(mid - 1, row);
                        h = (h + other) * 0.5f;
                    }
                    heights[base + col] = h;
                    pixels[i] = span == 1 ? source.surfaceTexel(i, 0)
                            : shift > 0 ? stripTexel(source, i, shift)
                            : RingSurfaceLod.detailRegion(source, left, row, left + span, row + 1, 0, true);
                }
            } else if (pairs && (complete ? medium : source == atlas)) {
                for (int col = 0; col < width; col++) {
                    int i = start + col;
                    if (complete) heights[base + col] = pairHeight(atlas, col, row);
                    pixels[i] = complete ? pairTexel(source, i) : partialPair(source, col, row, pixels[i]);
                }
            } else if (!complete && aligned && source == atlas) {
                for (int i = start; i < start + width; i++) pixels[i] = source.surfaceTexel(i, pixels[i]);
            } else if (complete && aligned && (source == atlas || medium)) {
                for (int col = 0; col < width; col++) {
                    heights[base + col] = medium ? mediumHeight(atlas, col, row) : source.cellHeight(col, row);
                    pixels[start + col] = source.surfaceTexel(start + col, 0);
                }
            } else {
                double z = geometry.minWidthZ() + (row + 0.5) * dz;
                for (int col = 0; col < width; col++) {
                    int i = start + col;
                    RingTerrainAtlas.SurfaceSample sample = (relief ? source : atlas).sample((col + 0.5) * dx, z);
                    if (complete) heights[base + col] = (float)sample.height();
                    pixels[i] = sampledTexel(atlas, source, sample, col, row, width, height,
                            complete ? sample.color() : pixels[i]);
                }
            }
            // Shade only after both neighbouring rows exist. Clamp at the two rims.
            if (row > 0) shadeRow(pixels, heights, width, row - 1, dx, dz, crown);
        }
        shadeRow(pixels, heights, width, height - 1, dx, dz, crown);
        return pixels;
    }

    private static void shadeRow(int[] pixels, float[] heights, int width, int row,
                                 double dx, double dz, CrownShade crown) {
        int start = row * width;
        int base = start % heights.length;
        int lower = Math.max(0, start - width) % heights.length;
        int upper = Math.min(pixels.length - width, start + width) % heights.length;
        for (int col = 0; col < width; col++) {
            int i = start + col;
            float center = heights[base + col];
            int shaded = RingSurfaceLod.shadeSurfaceColor(pixels[i] & 0xFFFFFF, center,
                    heightOr(heights, col == 0 ? base + width - 1 : base + col - 1, center),
                    heightOr(heights, col + 1 == width ? base : base + col + 1, center),
                    heightOr(heights, lower + col, center),
                    heightOr(heights, upper + col, center), dx, dz);
            if (crown != null) shaded = crown.apply(col, row, shaded);
            pixels[i] = (pixels[i] & 0xFF000000) | shaded;
        }
    }

    /** Beyond the split band Medium collapses to the same single surface
     * as High and Low. Keep the saved 2x2 crown in this texture so distant
     * trees do not brighten as the separated floor rises to meet the roof.
     * The anchor and its immediate neighbours fit the existing edit halo. */
    private record CrownShade(RingTerrainAtlas source, int width, int height, int span) {
        static CrownShade create(RingTerrainAtlas atlas, RingTerrainAtlas source, int width, int height) {
            if (!atlas.isComplete() || source.sampleStep() != 1) return null;
            int span = source.rows() == height && source.columns() % width == 0 ? source.columns() / width : 0;
            return new CrownShade(source, width, height, span);
        }

        int apply(int x, int z, int rgb) {
            int amount;
            if (span == 1) {
                int layer = source.cellLayer(x | 1, z | 1);
                if (layer == 0 || RingAtlasDeck.isSupport(layer) || (layer & 0x8000) != 0 || source.cellWaterCoverage(x, z) > 0) return rgb;
                amount = shade(x, z, source.cellHeight(x | 1, z | 1));
            } else if (span == 2) {
                // A Medium texel covers exactly one pair, with a single
                // shared odd-column anchor and no partial footprint.
                int left = x * 2;
                int layer = source.cellLayer(left + 1, z | 1);
                if (layer == 0 || RingAtlasDeck.isSupport(layer) || (layer & 0x8000) != 0
                        || source.cellWaterCoverage(left, z) > 0
                        || source.cellWaterCoverage(left + 1, z) > 0) return rgb;
                int top = source.cellHeight(left + 1, z | 1);
                amount = (shade(left, z, top) + shade(left + 1, z, top)) / 2;
            } else if (span > 1) {
                amount = region(x * span, (x + 1) * span, z, z + 1);
            } else {
                int left = (int)((long)x * source.columns() / width);
                int right = Math.max(left + 1, (int)((long)(x + 1) * source.columns() / width));
                int start = (int)((long)z * source.rows() / height);
                int end = Math.max(start + 1, (int)((long)(z + 1) * source.rows() / height));
                amount = region(left, right, start, end);
            }
            if (amount == 0) return rgb;
            int light = 256 - amount;
            // Each rounded channel fits its 16-bit lane. Leave light in alpha untouched.
            return (((rgb & 0xFF00FF) * light + 0x800080) >>> 8 & 0xFF00FF)
                    | (((rgb & 0xFF00) * light + 0x8000) >>> 8 & 0xFF00);
        }

        private int region(int left, int right, int start, int end) {
            long sum = 0;
            for (int row = start; row < end; row++) {
                for (int col = left; col < right; ) {
                    int anchor = col | 1;
                    int layer = source.cellLayer(anchor, row | 1);
                    if (RingAtlasDeck.isSupport(layer) || (layer & 0x8000) != 0) return 0; // the texture contains a deck's floor
                    int next = Math.min(right, anchor + 1);
                    if (layer != 0) {
                        int top = source.cellHeight(anchor, row | 1);
                        for (int i = col; i < next; i++) sum += shade(i, row, top);
                    }
                    col = next;
                }
            }
            if (sum == 0) return 0;
            // A tint applied after footprint averaging would also darken a
            // strip of exposed water. Leave mixed shoreline texels alone.
            for (int row = start; row < end; row++)
                for (int col = left; col < right; col++)
                    if (source.cellWaterCoverage(col, row) > 0) return 0;
            return (int)(sum / ((long)(right - left) * (end - start)));
        }

        // Recesses and steep crown sides receive less sky. Keep at least
        // 37% of the material, including for a low roof with the same tag.
        private int shade(int x, int z, int top) {
            int y = source.cellHeight(x, z);
            if (y > top + 2) return 0;
            int covered = clampInt(source.cellHeight(x - 1, z) - y, 0, 4)
                    + clampInt(source.cellHeight(x + 1, z) - y, 0, 4)
                    + clampInt(source.cellHeight(x, Math.max(0, z - 1)) - y, 0, 4)
                    + clampInt(source.cellHeight(x, Math.min(source.rows() - 1, z + 1)) - y, 0, 4);
            return Math.min(161, 79 + 9 * covered + 6 * clampInt(top - y, 0, 6));
        }
    }

    private static boolean reducedSource(RingTerrainAtlas atlas, RingTerrainAtlas source, int width, int height) {
        return atlas == source && source.isComplete() && source.sampleStep() == 1
                && (width < source.columns() || height < source.rows());
    }

    private static int sampledTexel(RingTerrainAtlas atlas, RingTerrainAtlas source,
                                    RingTerrainAtlas.SurfaceSample sample, int x, int z,
                                    int width, int height, int color) {
        if (reducedSource(atlas, source, width, height)) {
            return RingSurfaceLod.detailTexel(source, x, z, width, height, 0, true);
        }
        if (atlas.isComplete() && source != atlas) {
            boolean material = atlas.sampleStep() == RingLodQuality.MEDIUM.sampleStep()
                    || sourceRelief(atlas, source) || (sample.waterCoverage() > 0 && sample.waterCoverage() < 1);
            int rgb = material ? 0 : RingSurfaceLod.displayColor(color, sample.waterCoverage());
            return RingSurfaceLod.detailTexel(source, x, z, width, height, rgb, material);
        }
        int rgb = RingSurfaceLod.displayColor(color, sample.waterCoverage());
        int light = clampInt(Math.round(sample.blockLight() * 255.0 / 15.0), 0, 255);
        return light << 24 | rgb;
    }

    /** Each changed display sample can feed its own cell and the adjacent
     * cells through bilinear interpolation. Extend the projected interval by
     * a texel for the shading stencil. X wraps across the seam, Z stops. */
    static BitSet resampledArea(BitSet samples, int columns, int rows, int width, int height) {
        var result = new BitSet();
        for (int i = samples.nextSetBit(0); i >= 0; i = samples.nextSetBit(i + 1)) {
            int x = i % columns, z = i / columns;
            int left = (int)Math.floorDiv((long)(x - 1) * width, columns) - 1;
            int right = (int)ceilDiv((long)(x + 2) * width, columns) + 1;
            int bottom = Math.max(0, (int)Math.floorDiv((long)(z - 1) * height, rows) - 1);
            int top = Math.min(height, (int)ceilDiv((long)(z + 2) * height, rows) + 1);
            for (int row = bottom; row < top; row++) {
                int start = row * width;
                if (right - left >= width) {
                    result.set(start, start + width);
                    continue;
                }
                result.set(start + Math.max(0, left), start + Math.min(width, right));
                if (left < 0) result.set(start + width + left, start + width);
                if (right > width) result.set(start, start + right - width);
            }
        }
        return result;
    }

    /** Sparse counterpart of the general sampler. Keep the same half-texel
     * coordinates, preview selection and float rounding as the full pass. */
    static int[] resample(RingTerrainAtlas atlas, RingTerrainAtlas source, int[] previous,
                          BitSet affected, RingTerrainPreview preview, int width, int height) {
        if (affected.isEmpty()) return previous;
        int[] pixels = previous.clone();
        double dx = (double)atlas.geometry().circumferenceBlocks() / width;
        double dz = (double)atlas.geometry().widthBlocks() / height;
        var grid = new Grid(sourceRelief(atlas, source) ? source : atlas, preview, width, height, dx, dz);
        var crown = CrownShade.create(atlas, source, width, height);
        for (int i = affected.nextSetBit(0); i >= 0; i = affected.nextSetBit(i + 1)) {
            int x = i % width, z = i / width;
            var sample = grid.sample(x, z);
            int color = atlas.isComplete() ? sample.color() : grid.placeholder(x, z);
            int pixel = sampledTexel(atlas, source, sample, x, z, width, height, color);
            float center = atlas.isComplete() ? (float)sample.height() : grid.y(x, z);
            int shaded = RingSurfaceLod.shadeSurfaceColor(pixel & 0xFFFFFF, center,
                    grid.y(x == 0 ? width - 1 : x - 1, z), grid.y(x + 1 == width ? 0 : x + 1, z),
                    grid.y(x, Math.max(0, z - 1)), grid.y(x, Math.min(height - 1, z + 1)), dx, dz);
            if (crown != null) shaded = crown.apply(x, z, shaded);
            pixels[i] = (pixel & 0xFF000000) | shaded;
        }
        return pixels;
    }

    private record Grid(RingTerrainAtlas atlas, RingTerrainPreview preview, int width, int height,
                        double dx, double dz) {
        RingTerrainAtlas.SurfaceSample sample(int x, int z) {
            return atlas.sample((x + 0.5) * dx, atlas.geometry().minWidthZ() + (z + 0.5) * dz);
        }

        int placeholder(int x, int z) {
            int color = atlas.cellColor(RingSurfacePlaceholder.sampleIndex(x, width, atlas.columns()),
                    RingSurfacePlaceholder.sampleIndex(z, height, atlas.rows()));
            if (color >= 0) return color;
            return preview == null ? RingSurfacePlaceholder.NEUTRAL_GREY : preview.sampleColor(x, z, width, height);
        }

        float y(int x, int z) {
            if (atlas.isComplete()) return (float)sample(x, z).height();
            int col = RingSurfacePlaceholder.sampleIndex(x, width, atlas.columns());
            int row = RingSurfacePlaceholder.sampleIndex(z, height, atlas.rows());
            if (preview != null && !atlas.hasCell(col, row)) return preview.sampleHeight(x, z, width, height);
            return atlas.cellHeight(col, row);
        }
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
        var crown = CrownShade.create(atlas, source, width, height);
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
            if (crown != null) shaded = crown.apply(x, z, shaded);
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

    // At Low detail the usual footprint is a row of four or eight blocks.
    // The channel totals fit in 16 bits through 256 samples. For powers of
    // two the RGB floors and the rounded peak/mean light are exact shifts.
    private static int stripTexel(RingTerrainAtlas source, int index, int shift) {
        int start = index << shift;
        int rb = 0, green = 0, light = 0, peak = 0;
        for (int i = start, end = start + (1 << shift); i < end; i++) {
            int sample = source.surfaceTexel(i, 0);
            rb += sample & 0xFF00FF;
            green += sample & 0xFF00;
            light += sample >>> 24;
            peak = Math.max(peak, sample >>> 24);
        }
        int alpha = ((peak << shift) + light + (1 << shift)) >>> (shift + 1);
        return (alpha << 24) | (rb >>> shift & 0xFF00FF) | (green >>> shift & 0xFF00);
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

    private static int ceilDiv(long n, int d) { return Math.toIntExact(-Math.floorDiv(-n, d)); }
    private static int clampInt(long x, int min, int max) { return (int)Math.max(min, Math.min(max, x)); }
}

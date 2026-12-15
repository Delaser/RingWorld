package dev.ringworld.world;

import net.minecraft.world.level.material.MapColor;

/**
 * Pure colour/filtering helpers for the atlas-backed distant surface.
 *
 * <p>The client owns the GPU resources, but keeping the resampling rules here
 * makes the circumference seam and width-edge behaviour independently
 * testable.</p>
 */
public final class RingSurfaceLod {
    /**
     * Mean RGB of Minecraft 26.1.2's vanilla
     * {@code textures/block/mycelium_top.png}. Mycelium's generic map colour
     * is deliberately much more saturated than the block players actually
     * see, so the distant surface uses this texture-derived representative
     * colour instead.
     */
    public static final int VANILLA_MYCELIUM_TOP_RGB = 0x6F6365;

    public static final int VANILLA_SAND_TOP_RGB = 0xdbcfa3;

    // Thin plants such as wildflowers and reeds have the solid PLANT map
    // swatch even where the player sees mostly grass through their texture.
    // Use the exposed grass brightness for this exact dry swatch only.
    private static final int PLANT_GROUND = applyTextureLuminance(MapColor.GRASS.col, 147.0 / 255.0);

    /** Converts between native image ABGR and Atlas ARGB while preserving alpha and green. */
    public static int swapRedBlue(int color) {
        return (color & 0xFF00FF00) | ((color >>> 16) & 0xFF) | ((color & 0xFF) << 16);
    }

    public static int blockLightAlpha(double blockLight) {
        if (!Double.isFinite(blockLight)) {
            throw new IllegalArgumentException("block light must be finite");
        }
        return clampChannel(clamp(blockLight, 0.0, 15.0) * 255.0 / 15.0);
    }

    private RingSurfaceLod() { }

    static int displayColor(int rgb, double waterCoverage) {
        if (waterCoverage == 0.0 && (rgb & 0xFFFFFF) == MapColor.PLANT.col) return PLANT_GROUND;
        return RingWaterColor.tint(rgb, waterCoverage);
    }

    /** Resolve source light and, when requested, surface colour inside one display texel. */
    public static int detailTexel(RingTerrainAtlas source, int x, int y, int width, int height,
                                  int terrainRgb, boolean sourceColor) {
        int left = (int)((long)x * source.columns() / width);
        int top = (int)((long)y * source.rows() / height);
        int right = Math.max(left + 1, (int)((long)(x + 1) * source.columns() / width));
        int bottom = Math.max(top + 1, (int)((long)(y + 1) * source.rows() / height));
        return detailRegion(source, left, top, right, bottom, terrainRgb, sourceColor);
    }

    static int detailRegion(RingTerrainAtlas source, int left, int top, int right, int bottom,
                            int terrainRgb, boolean sourceColor) {
        int count = (right - left) * (bottom - top);
        int red = 0, green = 0, blue = 0, light = 0, peak = 0;
        for (int row = top; row < bottom; row++) {
            for (int col = left; col < right; col++) {
                int level;
                if (sourceColor) {
                    int texel = source.surfaceTexel(row * source.columns() + col, 0xFFFFFF);
                    level = (texel >>> 24) / 17;
                    red += texel >> 16 & 255;
                    green += texel >> 8 & 255;
                    blue += texel & 255;
                } else {
                    level = source.cellBlockLight(col, row);
                }
                light += level;
                peak = Math.max(peak, level);
            }
        }
        if (sourceColor) terrainRgb = (red / count << 16) | (green / count << 8) | blue / count;
        // Preserve a sub-texel lamp at reduced brightness, only in the texel containing it.
        double level = (peak + light / (double)count) * 0.5;
        int alpha = (int)Math.round(level * 255.0 / 15.0);
        return alpha << 24 | terrainRgb;
    }

    /** Encodes atlas coverage as transparency without inventing missing terrain. */
    public static int surfaceArgb(int rgb, double coverage) {
        if (!Double.isFinite(coverage)) {
            throw new IllegalArgumentException("surface coverage must be finite");
        }
        if (rgb < 0 || coverage <= 0.0) return 0;
        int alpha = clampChannel(clamp(coverage, 0.0, 1.0) * 255.0);
        return alpha << 24 | rgb & 0xFFFFFF;
    }

    /**
     * Applies the average luminance contributed by a block texture to a biome
     * tint. Vanilla multiplies grass, foliage, and water tint by textured
     * pixels; using the raw tint as a finished atlas colour makes the LOD
     * unnaturally bright.
     */
    public static int applyTextureLuminance(int rgb, double luminance) {
        if (!Double.isFinite(luminance) || luminance < 0.0) {
            throw new IllegalArgumentException("texture luminance must be finite and non-negative");
        }
        return scaleRgb(rgb, luminance);
    }

    /**
     * Uses a block's map colour when a dedicated server cannot evaluate
     * Minecraft's client-loaded biome colour maps.
     *
     * <p>{@code GrassColors} and {@code FoliageColors} allocate zero-filled
     * lookup tables in common code; the client resource reload replaces them,
     * but a dedicated server never does. Treating that zero as a real biome
     * tint made newly generated remote atlases overwhelmingly black.</p>
     */
    public static int applyTextureLuminanceWithMapFallback(
            int biomeTint, int mapColor, double luminance) {
        int tint = biomeTint & 0xFFFFFF;
        int fallback = mapColor & 0xFFFFFF;
        return applyTextureLuminance(tint == 0 && fallback != 0 ? fallback : tint, luminance);
    }

    /**
     * Adds restrained relief shading to a top-surface map colour.
     *
     * <p>The central star is locally overhead, so the primary term depends on
     * slope magnitude rather than an arbitrary compass-facing light. A small
     * local-height term keeps ridges and valleys readable after mipmapping.</p>
     */
    public static int shadeSurfaceColor(int rgb, double centerHeight,
                                        double leftHeight, double rightHeight,
                                        double lowerHeight, double upperHeight,
                                        double sampleSpacingX, double sampleSpacingZ) {
        if (!(sampleSpacingX > 0.0) || !(sampleSpacingZ > 0.0)) {
            throw new IllegalArgumentException("surface sample spacing must be positive");
        }
        // Flat patches of water and empty preview tiles have unit brightness.
        if (centerHeight == leftHeight && centerHeight == rightHeight
                && centerHeight == lowerHeight && centerHeight == upperHeight) return rgb & 0xFFFFFF;
        double gradientX = (rightHeight - leftHeight) / (2.0 * sampleSpacingX);
        double gradientZ = (upperHeight - lowerHeight) / (2.0 * sampleSpacingZ);
        double normalY = 1.0 / Math.sqrt(1.0 + gradientX * gradientX + gradientZ * gradientZ);
        double neighbourMean = (leftHeight + rightHeight + lowerHeight + upperHeight) * 0.25;
        double localRelief = clamp((centerHeight - neighbourMean) / 12.0, -1.0, 1.0);
        double brightness = clamp(0.82 + 0.18 * normalY + 0.045 * localRelief, 0.72, 1.04);
        // Each nonzero channel is at least 0.72 here, so adding half
        // before truncation is exact at every possible rounding boundary.
        int r = Math.min(255, (int)((rgb >>> 16 & 255) * brightness + 0.5));
        int g = Math.min(255, (int)((rgb >>> 8 & 255) * brightness + 0.5));
        int b = Math.min(255, (int)((rgb & 255) * brightness + 0.5));
        return r << 16 | g << 8 | b;
    }

    /**
     * Builds one box-filtered mip level. X is periodic and Z clamps at the
     * finite band edges, matching the sampler used by the renderer.
     */
    public static int[] buildNextMipArgb(int[] source, int sourceWidth, int sourceHeight) {
        return buildNextMip(source, sourceWidth, sourceHeight, true);
    }

    /**
     * Box-filters a terrain texture whose RGB is opaque surface colour and
     * whose alpha byte is independent block-light intensity. Unlike ordinary
     * alpha filtering, unlit terrain must still contribute its RGB.
     */
    public static int[] buildNextMipRgbLight(int[] source, int sourceWidth, int sourceHeight) {
        return buildNextMip(source, sourceWidth, sourceHeight, false);
    }

    /** Filter two opaque rows directly into a mip scanline, retaining the odd-width footprint. */
    public static void downsampleOpaquePair(int[] pair, int[] target, int offset) {
        int width = pair.length / 2;
        int next = Math.max(1, width >> 1);
        if (width < 1 || pair.length != width * 2 || offset < 0 || offset > target.length - next) {
            throw new IllegalArgumentException("invalid mip scanline");
        }
        if ((width & 1) != 0) {
            for (int x = 0; x < next; x++) {
                target[offset + x] = areaSample(pair, width, 2, next, 1, x, 0, false);
            }
        } else {
            for (int x = 0; x < width; x += 2) {
                target[offset++] = averageChannels(pair[x], pair[x + 1], pair[x + width], pair[x + width + 1]);
            }
        }
    }

    private static int[] buildNextMip(int[] source, int sourceWidth, int sourceHeight, boolean alphaWeighted) {
        if (sourceWidth <= 0 || sourceHeight <= 0
                || source.length != (long)sourceWidth * sourceHeight) {
            throw new IllegalArgumentException("invalid source mip dimensions");
        }
        int targetWidth = Math.max(1, sourceWidth >> 1);
        int targetHeight = Math.max(1, sourceHeight >> 1);
        int[] target = new int[targetWidth * targetHeight];
        filterMip(source, sourceWidth, sourceHeight, alphaWeighted, target);
        return target;
    }

    public static void buildNextMipRgbLight(int[] source, int width, int height, int[] target) {
        filterMip(source, width, height, false, target);
    }

    private static void filterMip(int[] source, int sourceWidth, int sourceHeight, boolean alphaWeighted, int[] target) {
        int targetWidth = Math.max(1, sourceWidth >> 1);
        int targetHeight = Math.max(1, sourceHeight >> 1);
        if (sourceWidth < 1 || sourceHeight < 1 || source.length != (long)sourceWidth * sourceHeight
                || target.length != (long)targetWidth * targetHeight) throw new IllegalArgumentException("mip dimensions");
        if ((sourceWidth > 1 && sourceWidth % 2 != 0) || (sourceHeight > 1 && sourceHeight % 2 != 0)) {
            for (int y = 0; y < targetHeight; y++) {
                for (int x = 0; x < targetWidth; x++) {
                    target[y * targetWidth + x] = areaSample(source, sourceWidth, sourceHeight,
                            targetWidth, targetHeight, x, y, alphaWeighted);
                }
            }
            return;
        }
        for (int y = 0; y < targetHeight; y++) {
            int y0 = Math.min(sourceHeight - 1, y * 2);
            int y1 = Math.min(sourceHeight - 1, y0 + 1);
            for (int x = 0; x < targetWidth; x++) {
                // Odd sizes went through areaSample above. Only a singleton repeats.
                int x0 = x * 2;
                int x1 = sourceWidth == 1 ? 0 : x0 + 1;
                int first = source[y0 * sourceWidth + x0], second = source[y0 * sourceWidth + x1];
                int third = source[y1 * sourceWidth + x0], fourth = source[y1 * sourceWidth + x1];
                target[y * targetWidth + x] = alphaWeighted
                        ? averageArgb(first, second, third, fourth)
                        : averageChannels(first, second, third, fourth);
            }
        }
        return;
    }

    // An odd dimension makes a destination texel overlap up to three source texels
    // on that axis. Integer overlap lengths keep both ends in the correct UV footprint.
    private static int areaSample(int[] source, int width, int height, int targetWidth, int targetHeight,
                                  int x, int y, boolean alphaWeighted) {
        long left = (long)x * width, top = (long)y * height;
        long right = left + width, bottom = top + height;
        long red = 0, green = 0, blue = 0, alpha = 0;
        for (int sy = (int)(top / targetHeight); (long)sy * targetHeight < bottom; sy++) {
            long rowStart = (long)sy * targetHeight;
            long overlapY = Math.min(bottom, rowStart + targetHeight) - Math.max(top, rowStart);
            for (int sx = (int)(left / targetWidth); (long)sx * targetWidth < right; sx++) {
                long colStart = (long)sx * targetWidth;
                long weight = overlapY * (Math.min(right, colStart + targetWidth) - Math.max(left, colStart));
                int pixel = source[sy * width + sx];
                alpha += weight * (pixel >>> 24);
                long colorWeight = alphaWeighted ? weight * (pixel >>> 24) : weight;
                red += colorWeight * (pixel >> 16 & 255);
                green += colorWeight * (pixel >> 8 & 255);
                blue += colorWeight * (pixel & 255);
            }
        }
        long area = (long)width * height;
        long colorWeight = alphaWeighted ? alpha : area;
        if (colorWeight == 0) return 0;
        return (int)((alpha + area / 2) / area) << 24
                | (int)((red + colorWeight / 2) / colorWeight) << 16
                | (int)((green + colorWeight / 2) / colorWeight) << 8
                | (int)((blue + colorWeight / 2) / colorWeight);
    }

    static int averageChannels(int first, int second, int third, int fourth) {
        // Add two independent channels per integer. Each lane needs only
        // ten bits (4 * 255 + 2), so no carry can reach the neighbouring
        // lane. Round both to nearest before dividing by four.
        final int lanes = 0x00ff00ff;
        int rb = (first & lanes) + (second & lanes) + (third & lanes) + (fourth & lanes) + 0x00020002;
        int ag = ((first >>> 8) & lanes) + ((second >>> 8) & lanes)
                + ((third >>> 8) & lanes) + ((fourth >>> 8) & lanes) + 0x00020002;
        return (rb >>> 2 & lanes) | (ag << 6 & 0xff00ff00);
    }

    private static int averageArgb(int first, int second, int third, int fourth) {
        int alpha = ((first >>> 24) + (second >>> 24)
                + (third >>> 24) + (fourth >>> 24) + 2) >> 2;
        int alphaTotal = (first >>> 24) + (second >>> 24)
                + (third >>> 24) + (fourth >>> 24);
        if (alphaTotal == 0) return 0;
        int red = ((first >> 16 & 0xFF) * (first >>> 24)
                + (second >> 16 & 0xFF) * (second >>> 24)
                + (third >> 16 & 0xFF) * (third >>> 24)
                + (fourth >> 16 & 0xFF) * (fourth >>> 24)
                + alphaTotal / 2) / alphaTotal;
        int green = ((first >> 8 & 0xFF) * (first >>> 24)
                + (second >> 8 & 0xFF) * (second >>> 24)
                + (third >> 8 & 0xFF) * (third >>> 24)
                + (fourth >> 8 & 0xFF) * (fourth >>> 24)
                + alphaTotal / 2) / alphaTotal;
        int blue = ((first & 0xFF) * (first >>> 24)
                + (second & 0xFF) * (second >>> 24)
                + (third & 0xFF) * (third >>> 24)
                + (fourth & 0xFF) * (fourth >>> 24)
                + alphaTotal / 2) / alphaTotal;
        return alpha << 24 | red << 16 | green << 8 | blue;
    }

    private static int scaleRgb(int rgb, double scale) {
        int red = clampChannel((rgb >> 16 & 0xFF) * scale);
        int green = clampChannel((rgb >> 8 & 0xFF) * scale);
        int blue = clampChannel((rgb & 0xFF) * scale);
        return red << 16 | green << 8 | blue;
    }

    private static int clampChannel(double value) {
        return Math.max(0, Math.min(255, (int)Math.round(value)));
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}

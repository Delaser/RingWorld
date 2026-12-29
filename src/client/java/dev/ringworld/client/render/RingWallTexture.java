package dev.ringworld.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ringworld.world.*;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;

/** Worker-only wall colour atlas. Four strips: two inner faces, then two outer faces. */
final class RingWallTexture {
    record ContentKey(RingGeometry geometry, RingWallStyle style, long seed,
                      int bottom, int top, int columns, int paletteHash,
                      long terrainHash) { }

    /** Only inner industrial motifs depend on Atlas heights at the rims. */
    static ContentKey contentKey(RingTerrainAtlas atlas, RingWallStyle style, long seed,
                                 int bottom, int top, int columns, int[] palette) {
        long terrainHash = 0L;
        if (RingIndustrialElements.enabled(style)) {
            var geometry = atlas.geometry();
            terrainHash = 0xcbf29ce484222325L;
            for (int side = 0; side < 2; side++) {
                int edge = side == 0 ? geometry.minWidthZ() : geometry.maxWidthZ();
                int inward = side == 0 ? 1 : -1;
                int anchorZ = edge + inward * (style.thicknessBlocks() + 3);
                int previousCenter = -1;
                Anchor anchorRange = null;
                for (int col = 0; col < columns; col++) {
                    int x = (int)((col + 0.5) * geometry.circumferenceBlocks() / columns);
                    var feature = RingIndustrialElements.feature(x, geometry.circumferenceBlocks(), seed, side);
                    if (feature.centerX() != previousCenter) {
                        anchorRange = anchors(atlas, feature, anchorZ, bottom);
                        previousCenter = feature.centerX();
                    }
                    terrainHash ^= anchorRange.base();
                    terrainHash *= 0x100000001b3L;
                    terrainHash ^= anchorRange.lowest();
                    terrainHash *= 0x100000001b3L;
                }
            }
        }
        return new ContentKey(atlas.geometry(), style, seed, bottom, top, columns,
                Arrays.hashCode(palette), terrainHash);
    }

    /** Four independent strips; stop before a mip would merge different wall faces. */
    static NativeImage[] buildMipmapped(RingTerrainAtlas atlas, RingWallStyle style, long seed,
                                        int bottom, int top, int columns, int[] palette,
                                        BooleanSupplier cancelled) {
        int rows = 1;
        while (rows < Math.min(512, Math.max(1, top - bottom))) rows <<= 1;
        NativeImage[] levels = new NativeImage[Integer.numberOfTrailingZeros(rows) + 1];
        try {
            for (int level = 0; level < levels.length; level++) {
                levels[level] = new NativeImage(Math.max(1, columns >> level), (rows * 4) >> level, false);
            }
            writeRows(atlas, style, seed, bottom, top, columns, rows, palette, cancelled,
                    (level, y, pixels, start) -> {
                        NativeImage image = levels[level];
                        for (int x = 0; x < image.getWidth(); x++) image.setPixelRGBA(x, y, RingSurfaceLod.swapRedBlue(pixels[start + x]));
                    });
            return levels;
        } catch (RuntimeException | Error failure) {
            for (NativeImage image : levels) if (image != null) image.close();
            throw failure;
        }
    }

    /** The row belongs to the builder and remains valid only during the call. */
    @FunctionalInterface
    interface RowSink {
        void write(int level, int y, int[] pixels, int start);
    }

    // The north and south strips share their base material. Only the two inner
    // faces have relief, with independent features and sampled ground heights.
    static void writeRows(RingTerrainAtlas atlas, RingWallStyle style, long seed, int bottom, int top,
                          int columns, int rows, int[] palette, BooleanSupplier cancelled, RowSink sink) {
        if (rows < 1 || Integer.bitCount(rows) != 1 || columns < 1) {
            throw new IllegalArgumentException("positive width and power-of-two strip height required");
        }
        int circumference = atlas.geometry().circumferenceBlocks();
        int height = Math.max(1, top - bottom);
        int[] xs = new int[columns];
        for (int col = 0; col < columns; col++) xs[col] = (int)((col + 0.5) * circumference / columns);
        int[][] north = rowPairs(columns, rows);
        int[][] south = rowPairs(columns, rows);
        for (int firstStrip = 0; firstStrip < 4; firstStrip += 2) {
            int depth = firstStrip == 0 ? style.thicknessBlocks() - 1 : 0;
            boolean lamps = palette.length == 101;
            int[] crest = lamps ? new int[columns] : null;
            var materials = new IntUnaryOperator[columns];
            for (int col = 0; col < columns; col++) {
                int x = xs[col];
                if (lamps) crest[col] = top - RingWallPattern.topCollapseDepth(style, x, depth, circumference, seed);
                materials[col] = style.equals(RingWallStyle.LEGACY)
                        ? y -> RingWallPattern.legacyMaterialRoll(x, y, atlas.geometry().minWidthZ() + depth)
                        : RingWallPattern.materialColumn(style, x, depth, circumference, seed);
            }
            boolean legacy = style.equals(RingWallStyle.LEGACY);
            boolean relief = firstStrip == 0 && depth > 0 && RingIndustrialElements.enabled(style);
            Motif[] left = relief ? motifs(atlas, style, seed, bottom, xs, 0) : null;
            Motif[] right = relief ? motifs(atlas, style, seed, bottom, xs, 1) : null;
            int previousY = bottom - 1;
            for (int row = 0; row < rows; row++) {
                if (cancelled.getAsBoolean()) throw new java.util.concurrent.CancellationException("obsolete wall texture");
                int y = bottom + (int)((row + 0.5) * height / rows);
                int start = (row & 1) * columns;
                if (y == previousY) {
                    System.arraycopy(north[0], columns - start, north[0], start, columns);
                    if (relief || legacy) System.arraycopy(south[0], columns - start, south[0], start, columns);
                } else {
                    for (int col = 0; col < columns; col++) {
                        int roll = materials[col].applyAsInt(y);
                        // Alpha stores inverse light coverage. Motifs replace occluded lamps.
                        boolean lantern = lamps && y < crest[col]
                                && RingWallPattern.seaLantern(style, xs[col], y, depth, circumference, seed);
                        int plain = 0xFF000000 | palette[roll];
                        int base = lantern ? palette[100] & 0xFFFFFF : plain;
                        north[0][start + col] = relief && left[col] != null
                                ? left[col].color(y, top, style.thicknessBlocks(), palette, base, plain) : base;
                        if (legacy) south[0][start + col] = 0xff000000
                                | palette[RingWallPattern.legacyMaterialRoll(xs[col], y, atlas.geometry().maxWidthZ() - depth)];
                        else if (relief) south[0][start + col] = right[col] != null
                                ? right[col].color(y, top, style.thicknessBlocks(), palette, base, plain) : base;
                    }
                    previousY = y;
                }
                // Filter both colour and light coverage by area. Produce each parent
                // as soon as its second child arrives, without reading back the image.
                for (int level = 0; level < north.length; level++) {
                    int line = row >> level;
                    int offset = (line & 1) * (north[level].length / 2);
                    if (level > 0) {
                        RingSurfaceLod.downsampleOpaquePair(north[level - 1], north[level], offset);
                        if (relief || legacy) RingSurfaceLod.downsampleOpaquePair(south[level - 1], south[level], offset);
                    }
                    int stripHeight = rows >> level;
                    sink.write(level, firstStrip * stripHeight + line, north[level], offset);
                    sink.write(level, (firstStrip + 1) * stripHeight + line, relief || legacy ? south[level] : north[level], offset);
                    if ((line & 1) == 0) break;
                }
            }
        }
    }

    private static int[][] rowPairs(int columns, int rows) {
        int[][] pairs = new int[Integer.numberOfTrailingZeros(rows) + 1][];
        for (int level = 0; level < pairs.length; level++) pairs[level] = new int[2 * Math.max(1, columns >> level)];
        return pairs;
    }

    private static Motif[] motifs(RingTerrainAtlas atlas, RingWallStyle style, long seed,
                                  int bottom, int[] xs, int side) {
        var g = atlas.geometry();
        int inset = style.thicknessBlocks() + 3;
        int anchor = side == 0 ? g.minWidthZ() + inset : g.maxWidthZ() - inset;
        Motif[] result = new Motif[xs.length];
        int center = -1;
        Anchor anchorRange = null;
        for (int i = 0; i < xs.length; i++) {
            var feature = RingIndustrialElements.feature(xs[i], g.circumferenceBlocks(), seed, side);
            if (!RingIndustrialElements.intersects(feature, 1 - style.thicknessBlocks(),
                    RingIndustrialElements.MAX_RELIEF)) continue;
            if (center != feature.centerX()) {
                center = feature.centerX();
                anchorRange = anchors(atlas, feature, anchor, bottom);
            }
            result[i] = new Motif(feature, anchorRange);
        }
        return result;
    }

    record Anchor(int base, int lowest) {
        // Terrain capture includes trees and later edits. Generation used the bare terrain.
        // Keep the existing motif, but don't shine a lamp through a plausible cutout or brace.
        boolean coversLamp(RingIndustrialElements.Feature feature, int y, int top, int thickness) {
            for (int h = Math.min(Math.min(y, base), top - 24); h >= Math.max(lowest, y - 32); h--) {
                if (RingIndustrialElements.roll(feature, y - h, top - h, 0, thickness)
                        != RingIndustrialElements.UNCHANGED) return true;
            }
            return false;
        }
    }

    private record Motif(RingIndustrialElements.Feature feature, Anchor anchor) {
        int color(int y, int top, int thickness, int[] palette, int background, int plain) {
            if ((background >>> 24) == 0 && anchor.coversLamp(feature, y, top, thickness)) {
                background = plain;
            }
            int base = anchor.base();
            if (y < base || y >= base + 33) return background;
            for (int relief = RingIndustrialElements.MAX_RELIEF; relief >= -Math.min(3, thickness - 1); relief--) {
                int roll = RingIndustrialElements.roll(feature, y - base, top - base, relief, thickness);
                if (roll >= 0) {
                    int rgb = palette[roll];
                    if (relief >= 0) return 0xFF000000 | rgb;
                    return 0xFF000000 | (int)((rgb >>> 16 & 255) * 0.48F) << 16
                            | (int)((rgb >>> 8 & 255) * 0.48F) << 8 | (int)((rgb & 255) * 0.48F);
                }
                if (roll == RingIndustrialElements.UNCHANGED && relief == 0) break;
            }
            return background;
        }
    }

    private static Anchor anchors(RingTerrainAtlas atlas, RingIndustrialElements.Feature feature,
                                   int anchorZ, int bottom) {
        int base = bottom, lowest = bottom;
        for (int dx : new int[]{-18, 0, 18}) {
            var sample = atlas.sample(feature.centerX() + dx, anchorZ);
            base = Math.max(base, sample.coverage() > 0 ? (int)Math.ceil(sample.height()) + 1 : 64);
            lowest = Math.max(lowest, groundEstimate(atlas, feature.centerX() + dx, anchorZ, bottom));
        }
        return new Anchor(base, lowest == bottom ? base : Math.min(base, lowest));
    }

    // Generation takes the highest of three bare-ground samples. Approximate each one
    // using the lowest captured surface in a footprint one relief deep, always inland.
    // Taking the highest of those estimates keeps steep hills from hiding real lamps.
    private static int groundEstimate(RingTerrainAtlas atlas, int x, int z, int bottom) {
        int step = atlas.sampleStep();
        int column = atlas.geometry().wrapBlockX(x) / step;
        int row = Math.floorDiv(z - atlas.geometry().minWidthZ(), step);
        int inland = z < 0 ? 1 : -1;
        int radius = RingIndustrialElements.MAX_RELIEF / step;
        int ground = Integer.MAX_VALUE;
        for (int dz = 0; dz <= radius; dz++) {
            int r = row + dz * inland;
            for (int dx = -radius; dx <= radius; dx++) {
                if (atlas.hasCell(column + dx, r)) {
                    ground = Math.min(ground, atlas.cellHeight(column + dx, r));
                }
            }
        }
        return ground == Integer.MAX_VALUE ? bottom : ground;
    }
}

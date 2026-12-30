package dev.ringworld.world;

import net.minecraft.world.level.material.MapColor;

/**
 * Voxel surface extracted from an immutable, complete one-block atlas.
 * A longitude tile owns its west edge, including the 1:2 transition. Its
 * eastern edge belongs to the next tile, except at the far-mesh boundary.
 * Only recorded intervals are cut out. There is no guess at underground air.
 */
public final class RingVoxelStrip {
    public static final int WIDTH = 64;
    public record Tile(int x, int step, int previousStep, boolean last) {}

    private final Tile tile;
    private final RingTerrainAtlas boundary;
    private final RingGeometry geometry;
    private final int width, rim, circumference, bands;
    private final double[] sin = new double[WIDTH + 1], cos = new double[WIDTH + 1];
    private final short[] floor, base, top;
    private final int[] side, roof, ground;
    private final boolean[] wet;
    private int faces;
    private RingSurfaceMesh.VertexConsumer out;

    public RingVoxelStrip(Tile tile, RingTerrainAtlas atlas, int rim, int bands) {
        this(tile, atlas, rim, bands, null);
    }

    /** Optional immutable upper-layer sample, including the west halo. */
    public RingVoxelStrip(Tile tile, RingTerrainAtlas atlas, int rim, int bands, int[] cover) {
        this(tile, atlas, rim, bands, cover, atlas);
    }

    /** The outer seam must meet the currently displayed full-ring mesh, even
     * when nearby terrain has already advanced to a more recent snapshot. */
    public RingVoxelStrip(Tile tile, RingTerrainAtlas atlas, int rim, int bands, int[] cover,
                          RingTerrainAtlas boundary) {
        this.tile = tile;
        this.boundary = boundary;
        this.rim = rim;
        this.bands = bands;
        geometry = atlas.geometry();
        width = geometry.widthBlocks();
        circumference = geometry.circumferenceBlocks();
        if (!atlas.isComplete() || atlas.sampleStep() != 1 || tile.x < 0 || tile.x % WIDTH != 0
                || tile.x + WIDTH > circumference || tile.step < 1 || tile.step > 2
                || tile.previousStep < 0 || tile.previousStep > 2 || width % 2 != 0
                || rim <= 0 || rim * 2 >= width || bands < 1) throw new IllegalArgumentException("voxel grid");
        int count = (WIDTH / tile.step + 1) * width;
        floor = new short[count];
        base = new short[count];
        top = new short[count];
        side = new int[count];
        roof = new int[count];
        ground = new int[count];
        wet = new boolean[count];
        for (int u = 0; u <= WIDTH; u += tile.step) {
            double angle = 2 * Math.PI * ((tile.x + u) % circumference) / circumference;
            sin[u] = Math.sin(angle);
            cos[u] = Math.cos(angle);
        }
        // Keep the west halo at its own resolution. Each row is addressed
        // in blocks, so a fine edge can expose just half a coarse face.
        for (int x = -tile.step; x < WIDTH; x += tile.step) {
            int scale = x < 0 ? tile.previousStep : tile.step;
            if (scale == 0) continue;
            int col = tile.x + (x < 0 ? -1 : x + scale - 1);
            int start = (x / tile.step + 1) * width;
            for (int z = rim; z < width - rim; z++) {
                int row = Math.min(width - rim - 1, z | (scale - 1));
                int i = start + z;
                int layer = atlas.cellLayer(col, row);
                int y = atlas.cellHeight(col, row);
                int rgb = atlas.cellColor(col, row);
                ground[i] = -1;
                floor[i] = base[i] = top[i] = (short)y;
                side[i] = atlas.cellSideColor(col, row);
                wet[i] = atlas.cellWaterCoverage(col, row) >= 8;
                int extra = cover == null ? 0 : cover[(x < 0 ? 0 : x + scale) * width + row];
                if (extra != 0 && (extra >>> 23) == y + 64 && (layer & 0x8000) == 0) {
                    int kind = extra & 7;
                    int cut = (extra >>> 17) & 63;
                    int depth = (extra >>> 11) & 63;
                    int air = (extra >>> 4) & 127;
                    int peak = y - cut;
                    top[i] = (short)peak;
                    base[i] = (short)(peak - depth);
                    floor[i] = (short)(peak - depth - air);
                    boolean water = (extra & 8) != 0;
                    wet[i] = water;
                    int dirt = water ? 0x254484 : 0x49391f;
                    if (depth > 0) {
                        ground[i] = water ? dirt : 0x314321;
                        side[i] = dirt;
                        roof[i] = kind == 4 ? 0x334a36 : rgb;
                    } else if (kind == 3) {
                        side[i] = 0xd8e3f0;
                    } else if (cut > 2 || water) {
                        side[i] = dirt;
                        ground[i] = water ? dirt : 0x466029;
                    } else if (side[i] == 0x7e7e7e) {
                        side[i] = 0x79583c;
                    }
                    continue;
                }
                if (layer == 0) continue;
                int thickness = 1 + ((layer >>> 5) & 15);
                int gap = layer & 31;
                boolean deck = (layer & 0x8000) != 0;
                int other = MapColor.byId((layer >>> 9) & 63).col;
                if (deck) y += thickness + gap;
                top[i] = (short)y;
                base[i] = (short)(y - thickness);
                floor[i] = (short)(y - thickness - gap);
                roof[i] = deck ? other : rgb;
                if (!deck) {
                    ground[i] = RingSurfaceMesh.coveredFloorColor(other);
                    side[i] = ground[i];
                }
            }
        }
        visit(null);
    }

    public int vertexCount() { return faces * 6; }
    public void emit(RingSurfaceMesh.VertexConsumer sink) {
        int expected = faces;
        visit(java.util.Objects.requireNonNull(sink));
        if (faces != expected) throw new IllegalStateException("voxel strip changed during emission");
    }

    private float row(int z) {
        return z == rim ? z - 0.5f : z == width - rim ? z + 0.5f : z;
    }

    private void visit(RingSurfaceMesh.VertexConsumer sink) {
        out = sink;
        faces = 0;
        int s = tile.step;
        // Spatial order keeps the GPU visibility runs local in both axes.
        for (int block = 0; block < width; block += 32) {
            int min = Math.max(block, rim), max = Math.min(block + 32, width - rim);
            if (min < max) strip(s, min, max);
        }
        out = null;
    }

    private void strip(int s, int min, int max) {
        for (int x = 0; x < WIDTH; x += s) {
            int start = (x / s + 1) * width;
            // Flat tops can be merged along Z without changing curvature.
            // Keep continuous texture coordinates and the original light map.
            for (int z = min; z < max;) {
                int i = start + z;
                int end = z + 1;
                while (end < max && floor[start + end] == floor[i]
                        && ground[start + end] == ground[i] && wet[start + end] == wet[i]) end++;
                flat(x, row(z), row(end), floor[i], ground[i], wet[i]);
                z = end;
            }
            int prev = x == 0 ? tile.previousStep : s;
            if (min == rim && prev == 0) stitch(0, start);
            if (min == rim && x + s == WIDTH && tile.last) stitch(WIDTH, start);
            for (int z = min; z < max; z++) {
                int i = start + z;
                if (z == rim || z % s == 0) {
                    int end = Math.min(width - rim, z + s - z % s);
                    if (base[i] < top[i]) {
                        // Retain the filtered and lit canopy colours on the upper surface.
                        int color = ground[i] < 0 ? roof[i] : -1;
                        flat(x, row(z), row(end), top[i], color, false);
                        flat(x, row(z), row(end), base[i], shade(roof[i], 0.54), false);
                    }
                    if (z != rim) boundary(i - 1, i, x, x + s, z, z);
                }
                if (prev != 0 && (prev == 1 || s == 1 || z == rim || z % s == 0)) {
                    int delta = Math.min(prev, s);
                    int end = Math.min(width - rim, z + delta - z % delta);
                    boundary(i - width, i, x, x, row(z), row(end));
                }
            }
        }
    }

    private void boundary(int a, int b, int x0, int x1, float z0, float z1) {
        if (floor[a] > floor[b]) exposed(floor[b], floor[a], b, side[a], x0, x1, z0, z1);
        if (floor[b] > floor[a]) exposed(floor[a], floor[b], a, side[b], x0, x1, z0, z1);
        if (base[a] < top[a]) exposed(Math.max(base[a], floor[b]), top[a], b, roof[a], x0, x1, z0, z1);
        if (base[b] < top[b]) exposed(Math.max(base[b], floor[a]), top[b], a, roof[b], x0, x1, z0, z1);
    }

    // Subtract the neighbour's second solid span, preserving the opening.
    private void exposed(int lo, int hi, int neighbour, int rgb, int x0, int x1, float z0, float z1) {
        if (hi <= lo) return;
        if (top[neighbour] <= lo || base[neighbour] >= hi) {
            wall(x0, x1, z0, z1, lo, lo, hi, hi, rgb);
            return;
        }
        if (lo < base[neighbour]) wall(x0, x1, z0, z1, lo, lo, base[neighbour], base[neighbour], rgb);
        if (hi > top[neighbour]) wall(x0, x1, z0, z1, top[neighbour], top[neighbour], hi, hi, rgb);
    }

    // Match the exact bilinear, sub-block heights and non-integral Z edges
    // of the original curved mesh. Each patch ends at a break in either grid.
    private void stitch(int x, int start) {
        float min = row(rim), max = row(width - rim);
        float a = min;
        float ha = height(x, a);
        int z = rim;
        for (int b = 1; b <= bands; b++) {
            float end = min + (max - min) * b / bands;
            float hb = height(x, end);
            float left = a;
            float h = ha;
            while (left < end) {
                float right = Math.min(end, row(z + 1));
                float h2 = right == end ? hb : ha + (hb - ha) * ((right - a) / (end - a));
                int i = start + z;
                float y = floor[i];
                if ((h - y) * (h2 - y) < 0) {
                    float cross = left + (right - left) * ((y - h) / (h2 - h));
                    wall(x, x, left, cross, y, y, h, y, side[i]);
                    wall(x, x, cross, right, y, y, y, h2, side[i]);
                } else if (h != y || h2 != y) {
                    wall(x, x, left, right, y, y, h, h2, side[i]);
                }
                if (right == row(z + 1)) z++;
                left = right;
                h = h2;
            }
            a = end;
            ha = hb;
        }
    }

    private float height(int x, float row) {
        return (float)boundary.sample(tile.x + x, geometry.minWidthZ()
                + Math.max(rim + 1, Math.min(row, width - rim - 1))).height();
    }

    private int shade(int rgb, double factor) {
        return out == null ? 0 : RingSurfaceLod.applyTextureLuminance(rgb, factor);
    }

    private void wall(int x, int u, float z, float v, float y, float y1, float t, float t1, int color) {
        faces++;
        if (out == null) return;
        out.sideColor(shade(color, x == u ? 0.93 : 1.04));
        point(x, z, y, 2);
        point(u, v, y1, 2);
        point(u, v, t1, 2);
        point(x, z, y, 2);
        point(u, v, t1, 2);
        point(x, z, t, 2);
    }

    private void flat(int x, float z, float v, float y, int color, boolean water) {
        faces++;
        if (out == null) return;
        out.sideColor(color);
        int tag = color >= 0 ? 2 : water ? -1 : 0;
        int u = x + tile.step;
        point(x, z, y, tag);
        point(u, z, y, tag);
        point(u, v, y, tag);
        point(x, z, y, tag);
        point(u, v, y, tag);
        point(x, v, y, tag);
    }

    private void point(int x, float z, float y, int tag) {
        double radius = geometry.physicalRadiusAt(y);
        float u = (float)(tile.x + x) / circumference;
        out.intrinsic(tile.x + x, y, geometry.minWidthZ() + z);
        out.vertex((float)(radius * sin[x]), (float)(-radius * cos[x]), geometry.minWidthZ() + z,
                tag == -1 ? -1 - u : tag + u, z / width);
    }
}

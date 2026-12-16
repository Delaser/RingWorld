package dev.ringworld.world;

import net.minecraft.world.level.biome.Climate;

/** Immutable, seed-specific loop through the Overworld's periodic climate field. */
final class RingRiverRoute {
    private static final int STEP = 16;
    private static final int ROW = 8;
    private final RingGeometry geometry;
    private final double[] centres;
    private final double[] widths;

    RingRiverRoute(RingGeometry geometry, long seed, int sea, Climate.Sampler sampler) {
        this(geometry, seed, (x, z) -> {
            // The same quart samples used by the biome source. Vanilla's river band
            // lies around zero weirdness. Positive depth here indicates high ground,
            // so penalize it, but let the channel go underground when unavoidable.
            var climate = sampler.sample(x >> 2, sea >> 2, z >> 2);
            return 2.8 * Math.min(1.0, Math.abs(climate.weirdness()) / 3000.0)
                    + 2.0 * Math.max(0.0, Math.min(1.0, climate.depth() / 4000.0));
        });
    }

    @FunctionalInterface
    interface Cost {
        double at(int x, int z);
    }

    RingRiverRoute(RingGeometry geometry, long seed, Cost climate) {
        this.geometry = geometry;
        int n = geometry.circumferenceChunks();
        centres = new double[n];
        widths = new double[n];
        double base = Math.max(6.0, Math.min(13.0, geometry.widthBlocks() * 0.047));
        int room = geometry.widthBlocks() / 2 - RingWallStyle.MAX_THICKNESS;
        int radius = Math.max(0, Math.min(20, (room - (int)(base * 1.4)) / ROW));
        int rows = radius * 2 + 1;
        // A one-row step bounds the coarse path slope to 1/2 even at the seam.
        // Store only the back pointers and two rows of running costs.
        byte[] previous = new byte[Math.multiplyExact(n, rows)];
        double[] costs = new double[rows], next = new double[rows];
        int start = 0;
        for (int i = 0; i < n; i++) {
            double aim = radius * (0.63 * noise(seed, n, i, 19)
                    + 0.37 * noise(~seed, n, i, 7));
            widths[i] = base * (1.0 + 0.24 * noise(seed + 11, n, i, 6)
                    + 0.12 * noise(seed - 9, n, i, 2));
            for (int j = 0; j < rows; j++) {
                int row = j - radius;
                double target = (row - aim) / Math.max(1.0, radius * 0.6);
                double cost = climate.at(i * STEP, row * ROW) + target * target
                        + 0.28 * noise(seed + row * 31, n, i, 4);
                int parent = j;
                double best = costs[j];
                if (j > 0 && costs[j - 1] + 0.11 < best) {
                    parent = j - 1;
                    best = costs[parent] + 0.11;
                }
                if (j + 1 < rows && costs[j + 1] + 0.11 < best) {
                    parent = j + 1;
                    best = costs[parent] + 0.11;
                }
                next[j] = cost + best;
                previous[i * rows + j] = (byte)parent;
                if (i == 0 && next[j] < next[start]) start = j;
            }
            if (i == 0) {
                for (int j = 0; j < rows; j++) if (j != start) next[j] = Double.POSITIVE_INFINITY;
            }
            double[] swap = costs;
            costs = next;
            next = swap;
        }
        int j = start;
        if (start > 0 && costs[start - 1] < costs[j]) j = start - 1;
        if (start + 1 < rows && costs[start + 1] < costs[j]) j = start + 1;
        for (int i = n - 1; i >= 0; i--) {
            centres[i] = ROW * (j - radius) + 2.6 * noise(seed ^ 0x5c71, n, i, 3);
            // The same convex spline weights interpolate centre and width.
            // Limit each control point so even the widest allowed walls
            // leave room for both banks between samples.
            widths[i] = Math.min(widths[i], (room - Math.abs(centres[i]) - 2.5) / 1.65);
            j = previous[i * rows + j];
        }
    }

    boolean intersectsBoatLane(int minX, int maxX, int minZ, int maxZ) {
        long count = Math.min(geometry.circumferenceBlocks(), (long)maxX - minX + 1);
        for (int i = 0; i < count; i++) {
            double z = centre(geometry.wrapBlockX(minX + i));
            if (minZ <= z + 2.5 && maxZ >= z - 2.5) return true;
        }
        return false;
    }

    double centre(double wrappedX) { return spline(centres, wrappedX); }
    double width(double wrappedX) { return spline(widths, wrappedX); }

    // Uniform cubic B-spline, including the final interval of the lap.
    private static double spline(double[] a, double x) {
        double u = x / STEP;
        int i = (int)u;
        int n = a.length;
        double t = u - i, s = 1 - t;
        return (a[(i + n - 1) % n] * s * s * s + a[i % n] * (4 - 6*t*t + 3*t*t*t)
                + a[(i + 1) % n] * (4 - 6*s*s + 3*s*s*s) + a[(i + 2) % n] * t * t * t) / 6;
    }

    private static double noise(long seed, int n, int i, int scale) {
        int periods = Math.max(1, n / scale);
        double x = (double)i * periods / n;
        int k = (int)x;
        double t = x - k;
        double a = random(seed, k);
        return a + (random(seed, (k + 1) % periods) - a) * t * t * (3 - 2 * t);
    }

    private static double random(long seed, int i) {
        long x = seed + (i + 1L) * 0x9E3779B97F4A7C15L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return ((x ^ (x >>> 31)) >>> 11) * 0x1.0p-52 - 1.0;
    }
}

package dev.ringworld.world;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/** Compares the actual reusable GPU target with the next complete mip chain. */
public final class RingSurfaceRowUpdates {
    private RingSurfaceRowUpdates() { }

    public static final int UPLOAD_BUDGET = 512 * 1024;
    public static final int WALL_UPLOAD_BUDGET = 4 * UPLOAD_BUDGET;
    private static final int MAX_CALLS_PER_BATCH = 32;
    private static final int MAX_PATCHES_PER_LEVEL = 128;
    private static final int BLOCK_WIDTH = 64;
    private static final int BLOCK_HEIGHT = 8;

    /** Worker-only. Each level keeps its own shape, including clipped right and bottom blocks. */
    public static Level hash(int[] pixels, int width, int height) {
        if (width <= 0 || height <= 0 || (long)width * height != pixels.length) {
            throw new IllegalArgumentException("invalid surface dimensions");
        }
        int columns = ceilDiv(width, BLOCK_WIDTH);
        long[] hashes = new long[columns * ceilDiv(height, BLOCK_HEIGHT)];
        Arrays.fill(hashes, 0xCBF29CE484222325L);
        for (int row = 0; row < height; row++) {
            int block = row / BLOCK_HEIGHT * columns;
            int end = (row + 1) * width;
            for (int start = row * width; start < end; start += BLOCK_WIDTH) {
                long hash = hashes[block];
                int limit = Math.min(end, start + BLOCK_WIDTH);
                for (int i = start; i < limit; i++) hash = (hash ^ pixels[i]) * 0x100000001B3L;
                hashes[block++] = hash;
            }
        }
        return new Level(width, height, BLOCK_WIDTH, BLOCK_HEIGHT, hashes);
    }

    /** A private staging chain owned by the serial worker during refresh. */
    public interface MipPixels {
        int get(int mip, int x, int y);
        void set(int mip, int x, int y, int argb);
    }

    /**
     * Refresh the actual staging pixels, independent of which GPU texture
     * will subsequently receive them. Compare the complete source arrays so
     * skipped or discarded frames never leave stale pixels. A null result
     * requests a full rebuild and has not touched the staging chain.
     */
    public static Level[] refresh(int[] before, int[] after, Level[] levels, MipPixels target) {
        if (levels.length == 0 || before.length != after.length) return null;
        int width = levels[0].width, height = levels[0].height;
        if ((long)width * height != after.length) return null;
        for (int mip = 1; mip < levels.length; mip++) {
            // Odd dimensions use the full area filter, not four fixed taps.
            var parent = levels[mip - 1];
            if (parent.width != levels[mip].width * 2 || parent.height != levels[mip].height * 2) return null;
        }
        if (before == after) return levels;
        int columns = ceilDiv(width, BLOCK_WIDTH);
        var changed = new BitSet(levels[0].hashes.length);
        for (int i = 0; i < after.length; ) {
            int offset = Arrays.mismatch(before, i, before.length, after, i, after.length);
            if (offset < 0) break;
            i += offset;
            int x = i % width;
            changed.set(i / width / BLOCK_HEIGHT * columns + x / BLOCK_WIDTH);
            i += Math.min(width - x, BLOCK_WIDTH - x % BLOCK_WIDTH);
        }
        if (changed.isEmpty()) return levels;
        if (changed.cardinality() * 6 > levels[0].hashes.length) return null;

        var result = levels.clone();
        for (int mip = 0; mip < levels.length; mip++) {
            var level = levels[mip];
            columns = ceilDiv(level.width, BLOCK_WIDTH);
            int nextColumns = ceilDiv(columns, 2);
            var next = new BitSet();
            // The displayed and spare GPU textures can still refer to the
            // previous hash arrays, even when staging can reuse its images.
            long[] hashes = level.hashes.clone();
            for (int i = changed.nextSetBit(0); i >= 0; i = changed.nextSetBit(i + 1)) {
                int row = i / columns, column = i % columns;
                int x0 = column * BLOCK_WIDTH, x1 = Math.min(level.width, x0 + BLOCK_WIDTH);
                int y0 = row * BLOCK_HEIGHT, y1 = Math.min(level.height, y0 + BLOCK_HEIGHT);
                long hash = 0xCBF29CE484222325L;
                for (int y = y0; y < y1; y++) {
                    for (int x = x0; x < x1; x++) {
                        int pixel = mip == 0 ? after[y * width + x]
                                : RingSurfaceLod.averageChannels(
                                        target.get(mip - 1, 2 * x, 2 * y), target.get(mip - 1, 2 * x + 1, 2 * y),
                                        target.get(mip - 1, 2 * x, 2 * y + 1), target.get(mip - 1, 2 * x + 1, 2 * y + 1));
                        target.set(mip, x, y, pixel);
                        hash = (hash ^ pixel) * 0x100000001B3L;
                    }
                }
                hashes[i] = hash;
                next.set(row / 2 * nextColumns + column / 2);
            }
            result[mip] = new Level(level.width, level.height, BLOCK_WIDTH, BLOCK_HEIGHT, hashes);
            changed = next;
        }
        return result;
    }

    public static final class Level {
        private final int width, height, dx, dy;
        private final long[] hashes;

        private Level(int width, int height, int dx, int dy, long[] hashes) {
            this.width = width;
            this.height = height;
            this.dx = dx;
            this.dy = dy;
            this.hashes = hashes;
        }

        private boolean sameShape(Level other) {
            return other != null && width == other.width && height == other.height
                    && dx == other.dx && dy == other.dy;
        }

        private void compare(int mip, Level before, List<Patch> patches) {
            int columns = ceilDiv(width, dx);
            BitSet dirty = new BitSet(hashes.length);
            for (int i = 0; i < hashes.length; i++) {
                if (before.hashes[i] != hashes[i]) dirty.set(i);
            }
            int start = patches.size();
            int first = dirty.nextSetBit(0);
            while (first >= 0) {
                if (patches.size() - start >= MAX_PATCHES_PER_LEVEL) {
                    // A very fragmented level costs more in driver calls than a single image.
                    patches.subList(start, patches.size()).clear();
                    patches.add(new Patch(mip, 0, 0, width, height));
                    break;
                }
                int x = first % columns;
                int count = Math.min(columns - x, dirty.nextClearBit(first) - first);
                int y = first / columns;
                int end = first;
                do {
                    dirty.clear(end, end + count);
                    end += columns;
                } while (end < hashes.length && dirty.nextClearBit(end) >= end + count);
                patches.add(new Patch(mip, x * dx, y * dy, Math.min(count * dx, width - x * dx),
                        Math.min((end / columns - y) * dy, height - y * dy)));
                first = dirty.nextSetBit(first + count);
            }
        }
    }

    public static boolean compatible(Level[] current, Level[] next) {
        if (current == null || current.length != next.length) return false;
        for (int i = 0; i < next.length; i++) if (!next[i].sameShape(current[i])) return false;
        return true;
    }

    public static boolean unchanged(Level[] current, Level[] next) {
        if (!compatible(current, next)) return false;
        for (int i = 0; i < next.length; i++) if (!Arrays.equals(current[i].hashes, next[i].hashes)) return false;
        return true;
    }

    private record Patch(int mip, int x, int y, int width, int height) { }

    @FunctionalInterface
    public interface RegionUpload {
        void upload(int mip, int x, int y, int width, int height);
    }

    /** Render-thread plan. No pixels are read until transfer, and a fresh target gets every level. */
    public static final class Cursor {
        private final List<Patch> patches = new ArrayList<>();
        private final int width;
        private final int patchTexels;
        private int index, row;
        private ByteBuffer scratch;
        private int batchCapacity;

        /** A new wall allocation always needs every row. No hash tables or packing buffer are necessary. */
        public Cursor(int width, int height, int levels) {
            if (width <= 0 || height <= 0 || levels <= 0 || levels > Integer.SIZE - 1) {
                throw new IllegalArgumentException("invalid texture dimensions");
            }
            this.width = width;
            patchTexels = -1;
            for (int i = 0; i < levels; i++) {
                patches.add(new Patch(i, 0, 0, Math.max(1, width >> i), Math.max(1, height >> i)));
            }
        }

        public Cursor(Level[] resident, Level[] next) {
            width = next.length == 0 ? 0 : next[0].width;
            boolean compatible = compatible(resident, next);
            long total = 0;
            for (int i = 0; i < next.length; i++) {
                total += (long)next[i].width * next[i].height;
            }
            for (int i = 0; i < next.length; i++) {
                if (compatible) next[i].compare(i, resident[i], patches);
                else patches.add(new Patch(i, 0, 0, next[i].width, next[i].height));
            }
            long changed = 0;
            for (Patch p : patches) changed += (long)p.width * p.height;
            patchTexels = compatible && changed <= UPLOAD_BUDGET && changed * 2 < total ? (int)changed : -1;
        }

        /** Zero is an exact hit. A negative result means copying the displayed texture is not worthwhile. */
        public int smallPatchTexels() { return patchTexels; }
        public boolean done() { return index == patches.size(); }

        public int transferPatches(int budget, RegionUpload upload) {
            if (budget < width) throw new IllegalArgumentException("budget must fit one full row");
            int texels = 0;
            budget = Math.min(budget, Math.max(width, WALL_UPLOAD_BUDGET));
            batchCapacity = patchTexels > 0 ? Math.min(patchTexels, budget) : budget;
            if (scratch != null) scratch.clear();
            for (int calls = 0; !done() && calls < MAX_CALLS_PER_BATCH; calls++) {
                Patch patch = patches.get(index);
                int count = Math.min(patch.height - row, (budget - texels) / patch.width);
                if (count == 0) break;
                upload.upload(patch.mip, patch.x, patch.y + row, patch.width, count);
                row += count;
                texels += count * patch.width;
                if (row == patch.height) { index++; row = 0; }
            }
            return texels;
        }

        /** Byte-buffer GPU adapters require tightly packed rectangles. Full rows stay zero-copy.
         * All slices in one encoder submission are disjoint, even on a deferred backend. */
        public ByteBuffer pixels(ByteBuffer source, int stride, int x, int y, int w, int h) {
            int length = w * Integer.BYTES;
            int start = source.position() + y * stride + x * Integer.BYTES;
            if (length == stride || h == 1) return source.slice(start, h * length);
            if (scratch == null || scratch.capacity() / Integer.BYTES < batchCapacity) {
                scratch = ByteBuffer.allocateDirect(Math.multiplyExact(batchCapacity, Integer.BYTES));
            }
            ByteBuffer target = scratch.slice(scratch.position(), h * length);
            for (int i = 0; i < h; i++) {
                target.put(i * length, source, start + i * stride, length);
            }
            scratch.position(scratch.position() + h * length);
            return target;
        }

        public Cursor(long[][] resident, long[][] next, int width) {
            this(scanlines(resident, width), scanlines(next, width));
        }

        public int transferNext(int budget, Upload upload) {
            return transferPatches(budget, (mip, x, y, w, h) -> {
                if (x != 0 || w != Math.max(1, width >> mip)) {
                    throw new IllegalStateException("partial width requires a rectangle upload");
                }
                upload.rows(mip, y, h);
            });
        }
    }

    // Scanline callers share the same transfer logic with a one-row, full-width block.
    private static Level[] scanlines(long[][] hashes, int width) {
        if (hashes == null) return null;
        Level[] levels = new Level[hashes.length];
        for (int i = 0; i < levels.length; i++) {
            int stride = Math.max(1, width >> i);
            levels[i] = new Level(stride, hashes[i].length, stride, 1, hashes[i]);
        }
        return levels;
    }

    public static int smallPatchTexels(long[][] displayed, int displayedWidth, long[][] next, int width) {
        return displayedWidth == width ? new Cursor(displayed, next, width).smallPatchTexels() : -1;
    }

    @FunctionalInterface
    public interface Upload {
        void rows(int mip, int first, int count);
    }

    public static long transfer(long[][] resident, long[][] next, int width, Upload upload) {
        var cursor = new Cursor(resident, next, width);
        long transferred = 0;
        while (!cursor.done()) transferred += cursor.transferNext(Integer.MAX_VALUE, upload);
        return transferred;
    }

    private static int ceilDiv(long n, int d) { return Math.toIntExact(-Math.floorDiv(-n, d)); }
}

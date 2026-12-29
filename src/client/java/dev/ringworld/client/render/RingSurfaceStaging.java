package dev.ringworld.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingSurfaceLod;
import dev.ringworld.world.RingSurfaceRowUpdates;
import dev.ringworld.world.RingSurfaceWork;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/**
 * Staging for one render generation. At most one spare mip chain (21.34 MiB)
 * is retained between closely spaced updates. The worker borrows it only
 * after the render thread has finished every upload of the preceding frame.
 * No staging pixels are shared with a displayed GPU texture.
 */
final class RingSurfaceStaging implements AutoCloseable {
    private static final long KEEP_NANOS = 14_000_000_000L;
    private static final int MAX_PIXELS = 4_194_304;
    final RingSurfaceWork work = RingSurfaceWork.forTextureStaging();
    private Spare spare;
    private volatile long lastReturn;
    private boolean closed;

    private record Spare(int[] source, NativeImage[] levels, RingSurfaceRowUpdates.Level[] hashes)
            implements RingSurfaceRowUpdates.MipPixels {
        public int get(int mip, int x, int y) { return RingSurfaceLod.swapRedBlue(levels[mip].getPixelRGBA(x, y)); }
        public void set(int mip, int x, int y, int argb) { levels[mip].setPixelRGBA(x, y, RingSurfaceLod.swapRedBlue(argb)); }
    }

    /** The build exclusively owns these native images up to its close. */
    final class Images implements AutoCloseable {
        private final long generation;
        private final NativeImage[] levels;
        private final RingSurfaceRowUpdates.Level[] hashes;
        private int[] reusable;
        private boolean released;

        private Images(long generation, NativeImage[] levels, RingSurfaceRowUpdates.Level[] hashes, int[] reusable) {
            this.generation = generation;
            this.levels = levels;
            this.hashes = hashes;
            this.reusable = reusable;
        }

        long generation() { return generation; }
        NativeImage[] levels() { return levels; }
        int columns() { return levels[0].getWidth(); }
        int rows() { return levels[0].getHeight(); }
        RingSurfaceRowUpdates.Level[] hashes() { return hashes; }

        @Override public void close() {
            if (released) return;
            released = true;
            if (reusable == null) dispose(levels);
            else recycle(new Spare(reusable, levels, hashes));
            reusable = null;
        }
    }

    /** Runs on the serial texture worker only. Never hold the lock during a build. */
    Images build(RingSurfaceWork.Prepared frame, int width, int height, long generation, BooleanSupplier obsolete) {
        long started = System.nanoTime();
        int[] pixels = frame.pixels();
        int[] reusable = pixels.length <= MAX_PIXELS && work.retains(frame) ? pixels : null;
        Spare previous = take();
        if (previous != null && (reusable == null || previous.levels[0].getWidth() != width
                || previous.levels[0].getHeight() != height)) {
            dispose(previous.levels);
            previous = null;
        }
        // Minecraft reports raw shifted mip dimensions. Stop before the
        // smaller side of a non-square texture would reach zero.
        int count = Integer.SIZE - Integer.numberOfLeadingZeros(Math.min(width, height));
        NativeImage[] levels = previous == null ? new NativeImage[count] : previous.levels;
        try {
            if (obsolete.getAsBoolean()) throw new CancellationException("obsolete surface job");
            if (previous != null && frame.updatedTexels() < pixels.length) {
                var refreshed = RingSurfaceRowUpdates.refresh(previous.source, pixels, previous.hashes, previous);
                if (refreshed != null) {
                    report(true, started);
                    return new Images(generation, levels, refreshed, reusable);
                }
            }
            var hashes = new RingSurfaceRowUpdates.Level[count];
            int[] levelPixels = pixels;
            for (int level = 0; level < count; level++) {
                if (obsolete.getAsBoolean()) throw new CancellationException("obsolete surface job");
                if (levels[level] == null) levels[level] = new NativeImage(width, height, false);
                NativeImage image = levels[level];
                hashes[level] = RingSurfaceRowUpdates.hash(levelPixels, width, height);
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                    image.setPixelRGBA(x, y, RingSurfaceLod.swapRedBlue(levelPixels[y * width + x]));
                }
                if (level + 1 < count) {
                    levelPixels = RingSurfaceLod.buildNextMipRgbLight(levelPixels, width, height);
                    width >>= 1;
                    height >>= 1;
                }
            }
            report(false, started);
            return new Images(generation, levels, hashes, reusable);
        } catch (RuntimeException | Error failure) {
            dispose(levels);
            throw failure;
        }
    }

    private static void report(boolean partial, long started) {
        if (Boolean.getBoolean("ringworld.profileSurfaceBuilds")) {
            RingWorldMod.LOGGER.info("RingWorld Atlas mip staging: {} in {} ms",
                    partial ? "sparse" : "full", (System.nanoTime() - started) / 1_000_000.0);
        }
    }

    private synchronized Spare take() {
        var available = spare;
        spare = null;
        lastReturn = 0;
        return available;
    }

    private synchronized void recycle(Spare returned) {
        if (closed || spare != null) {
            dispose(returned.levels);
            return;
        }
        spare = returned;
        lastReturn = System.nanoTime();
    }

    void expire(long now, RingSurfaceWorker worker) {
        long returned = lastReturn;
        if (returned == 0 || now - returned < KEEP_NANOS) return;
        NativeImage[] expired;
        synchronized (this) {
            if (returned != lastReturn || spare == null) return;
            expired = take().levels;
        }
        worker.release(() -> dispose(expired));
    }

    @Override public synchronized void close() {
        closed = true;
        if (spare != null) dispose(take().levels);
    }

    private static void dispose(NativeImage[] images) {
        for (var image : images) if (image != null) image.close();
    }
}

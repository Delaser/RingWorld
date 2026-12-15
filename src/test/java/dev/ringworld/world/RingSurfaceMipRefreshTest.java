package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfaceMipRefreshTest {
    private static class Chain implements RingSurfaceRowUpdates.MipPixels {
        final int width;
        final int[][] pixels;
        RingSurfaceRowUpdates.Level[] hashes;
        int writes;

        Chain(int[] base, int width, int height) {
            this.width = width;
            int levels = Integer.SIZE - Integer.numberOfLeadingZeros(Math.min(width, height));
            pixels = new int[levels][];
            hashes = new RingSurfaceRowUpdates.Level[levels];
            for (int l = 0; l < levels; l++) {
                pixels[l] = base.clone();
                hashes[l] = RingSurfaceRowUpdates.hash(base, width, height);
                if (l + 1 < levels) base = RingSurfaceLod.buildNextMipRgbLight(base, width, height);
                width >>= 1;
                height >>= 1;
            }
        }

        public int get(int mip, int x, int y) { return pixels[mip][y * (width >> mip) + x]; }
        public void set(int mip, int x, int y, int argb) {
            pixels[mip][y * (width >> mip) + x] = argb;
            writes++;
        }
    }

    @Test void sparseColourAndLightEditsMatchFreshMipChainsEvenAfterSkippedRevisions() {
        var random = new Random(2604);
        for (int width : new int[]{1024, 1216}) {
            int height = 64;
            int[] base = random.ints(width * height).toArray();
            var staged = new Chain(base, width, height);
            var heldByGpu = staged.hashes;
            var original = new Chain(base, width, height);
            int[] edited = base.clone();
            for (int step = 0; step < 32; step++) {
                edited[step % 2 == 0 ? 0 : edited.length - 1] ^= 0x81000000;
                edited[width * random.nextInt(height) + (step * 64 + 63) % width] ^= 0x00308001;
                if (step % 3 == 0) continue;
                var next = RingSurfaceRowUpdates.refresh(base, edited, staged.hashes, staged);
                assertNotNull(next);
                var fresh = new Chain(edited, width, height);
                assertTrue(RingSurfaceRowUpdates.unchanged(fresh.hashes, next));
                for (int l = 0; l < staged.pixels.length; l++) assertArrayEquals(fresh.pixels[l], staged.pixels[l]);
                assertTrue(RingSurfaceRowUpdates.unchanged(original.hashes, heldByGpu));
                assertTrue(staged.writes < edited.length / 3);
                staged.writes = 0;
                base = edited;
                edited = base.clone();
                staged.hashes = next;
            }
        }
    }

    @Test void denseOrOddMipFootprintsUseTheFullBuilderWithoutTouchingTheStagingPixels() {
        for (int width : new int[]{1024, 1023, 1022}) {
            int[] source = new int[width * 64];
            var staged = new Chain(source, width, 64);
            int[] edited = source.clone();
            if (width == 1024) Arrays.fill(edited, -1);
            else edited[0] = -1;
            assertNull(RingSurfaceRowUpdates.refresh(source, edited, staged.hashes, staged));
            assertEquals(0, staged.writes);
        }
    }

    @Test void unchangedArraysDoNotWriteAnyMipOrReplaceTheGpuHashes() {
        int[] source = new int[1024 * 64];
        var staged = new Chain(source, 1024, 64);
        assertSame(staged.hashes, RingSurfaceRowUpdates.refresh(source, source.clone(), staged.hashes, staged));
        assertEquals(0, staged.writes);
    }
}

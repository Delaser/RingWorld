package dev.ringworld.world;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfacePatchesTest {
    private static RingSurfaceRowUpdates.Level[] hashes(int[][] levels, int width) {
        var result = new RingSurfaceRowUpdates.Level[levels.length];
        for (int i = 0; i < levels.length; i++) {
            result[i] = RingSurfaceRowUpdates.hash(levels[i], width, levels[i].length / width);
            width = Math.max(1, width >> 1);
        }
        return result;
    }

    @Test
    void sparseEditsUseBothSidesOfTheWrapAndEveryMipOfTheActualTarget() {
        int width = 4099;
        var empty = new int[][]{new int[width * 35], new int[2049 * 17], new int[1024 * 8]};
        var resident = new int[][]{empty[0].clone(), empty[1].clone(), empty[2].clone()};
        resident[0][31 * width + 945] = 2;
        resident[1][923] = 4;
        var next = new int[][]{empty[0].clone(), empty[1].clone(), empty[2].clone()};
        next[0][8 * width] = 7;
        next[0][next[0].length - 1] = -1;
        next[2][22] = 12;
        var cursor = new RingSurfaceRowUpdates.Cursor(hashes(resident, width), hashes(next, width));
        assertEquals(4 * 64 * 8 + 3 * 3, cursor.smallPatchTexels());
        assertEquals(cursor.smallPatchTexels(), transfer(cursor, resident, next, width, width));
        assertTrue(RingSurfaceRowUpdates.unchanged(hashes(resident, width), hashes(next, width)));
        assertFalse(RingSurfaceRowUpdates.unchanged(hashes(resident, width), hashes(empty, width)));
        assertTrue(new RingSurfaceRowUpdates.Cursor(hashes(next, width), hashes(next, width)).done());
    }

    @Test
    void fragmentedAndClippedPatchesAreCompleteAndBounded() {
        var random = new Random(0x72696E67L);
        for (int width : new int[]{1, 17, 64, 129, 513, 2049}) {
            int height = 153;
            int[][] data = {new int[width * height]};
            int[][] next = {new int[width * height]};
            for (int changes : new int[]{1, 17, 109, 2001}) {
                for (int j = 0; j < changes; j++) next[0][random.nextInt(next[0].length)] = random.nextInt();
                var cursor = new RingSurfaceRowUpdates.Cursor(hashes(data, width), hashes(next, width));
                assertTrue(transfer(cursor, data, next, width, width * 9) > 0);
            }
            var empty = new RingSurfaceRowUpdates.Cursor(null, hashes(data, width));
            assertEquals(width * height, transfer(empty, new int[][]{new int[width * height]}, data, width, width * 7));
        }
    }

    @Test
    void fullWallTransferResumesAcrossAllFourStripsWithoutGaps() {
        int width = 16_384, height = 1024, levels = 9;
        var cursor = new RingSurfaceRowUpdates.Cursor(width, height, levels);
        int[] next = new int[levels];
        int batches = 0;
        while (!cursor.done()) {
            int amount = cursor.transferPatches(RingSurfaceRowUpdates.WALL_UPLOAD_BUDGET, (level, x, y, w, h) -> {
                assertEquals(0, x);
                assertEquals(width >> level, w);
                assertEquals(next[level], y);
                next[level] += h;
            });
            assertTrue(amount > 0 && amount <= RingSurfaceRowUpdates.WALL_UPLOAD_BUDGET);
            batches++;
        }
        for (int level = 0; level < levels; level++) assertEquals(height >> level, next[level]);
        assertEquals(11, batches);
    }

    @Test
    void equalHashGridLengthsCannotHideShapeChanges() {
        var old = hashes(new int[][]{new int[63 * 7]}, 63);
        int[][] image = {new int[64 * 8]};
        assertFalse(RingSurfaceRowUpdates.compatible(old, hashes(image, 64)));
        var cursor = new RingSurfaceRowUpdates.Cursor(old, hashes(image, 64));
        assertEquals(-1, cursor.smallPatchTexels());
        assertEquals(512, transfer(cursor, image, image, 64, 128));
        assertThrows(IllegalArgumentException.class, () -> RingSurfaceRowUpdates.hash(new int[3], 2, 2));
    }

    private record Copy(int mip, int x, int y, int width, int height, ByteBuffer bytes) { }

    private static int transfer(RingSurfaceRowUpdates.Cursor cursor, int[][] data, int[][] next, int width, int budget) {
        ByteBuffer[] sources = new ByteBuffer[next.length];
        for (int i = 0; i < sources.length; i++) {
            sources[i] = ByteBuffer.allocateDirect(next[i].length * 4 + 8).position(8);
            sources[i].asIntBuffer().put(next[i]);
        }
        int total = 0;
        while (!cursor.done()) {
            var batch = new ArrayList<Copy>();
            int count = cursor.transferPatches(budget, (mip, x, y, w, h) -> {
                var image = sources[mip];
                var bytes = cursor.pixels(image, Math.max(1, width >> mip) * 4, x, y, w, h);
                assertEquals(8, image.position());
                assertEquals(w * h * Integer.BYTES, bytes.remaining());
                assertTrue(bytes.isDirect());
                batch.add(new Copy(mip, x, y, w, h, bytes));
            });
            assertTrue(count > 0 && count <= budget);
            assertTrue(batch.size() <= 32);
            assertEquals(count, batch.stream().mapToInt(p -> p.width * p.height).sum());
            // Read only after the whole batch is prepared, as a deferred encoder might.
            for (Copy p : batch) {
                int stride = Math.max(1, width >> p.mip);
                var pixels = p.bytes.asIntBuffer();
                for (int j = p.y; j < p.y + p.height; j++) {
                    pixels.get(data[p.mip], j * stride + p.x, p.width);
                }
            }
            total += count;
        }
        for (int i = 0; i < next.length; i++) assertArrayEquals(next[i], data[i]);
        return total;
    }
}

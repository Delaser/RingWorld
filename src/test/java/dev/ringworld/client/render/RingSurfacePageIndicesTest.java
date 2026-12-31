package dev.ringworld.client.render;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import static org.junit.jupiter.api.Assertions.*;

class RingSurfacePageIndicesTest {
    @Test void largeHighUsesBoundedBuildersWithoutSplittingOrRenumberingAnyPage() {
        int page = RingSurfacePageIndices.PAGE_VERTICES;
        int batch = page * RingSurfacePageIndices.Batches.PAGES;
        for (int vertices : new int[]{3, page, batch - 3, batch, batch + 3, 0xffffff,
                0xffffff + 3, 2 * 16_384 * 128 * 6 + 123}) {
            var plan = new RingSurfacePageIndices.Batches(vertices);
            int next = 0;
            for (int i = 0; i < plan.batchCount(); i++) {
                int count = plan.batchVertices(i);
                assertTrue(count > 0 && count <= 0xffffff);
                if (i + 1 < plan.batchCount()) assertEquals(0, count % page);
                for (int j = 0; j < count; j += page) {
                    int slot = plan.firstPage(i) + j / page;
                    assertEquals(i, plan.batch(slot));
                    assertEquals(j, plan.firstVertexInBatch(slot));
                    assertEquals(next + j, slot * page);
                }
                next += count;
            }
            assertEquals(vertices, next);
            assertEquals(Math.ceilDiv(vertices, page), plan.pageCount());
        }
    }

    @Test void expandsToTheExactByteStreamAcrossPagesIncludingDifferentUvsAndColours() {
        int page = RingSurfacePageIndices.PAGE_VERTICES;
        int count = page + 36;
        int stride = RingSurfacePageIndices.STRIDE;
        byte[] original = new byte[count * stride];
        ByteBuffer source = ByteBuffer.wrap(original).order(ByteOrder.nativeOrder());
        for (int i = 0; i < count; i++) {
            int j = i % 54;
            source.putLong(j % 3);
            source.putLong(j % 9);
            source.putLong(j);
        }
        // Give the short final page six repeating vertices.
        for (int i = page + 6; i < count; i++)
            System.arraycopy(original, (page + (i - page) % 6) * stride, original, i * stride, stride);
        ByteBuffer packed = ByteBuffer.wrap(original.clone()).order(ByteOrder.nativeOrder());
        int[] unique = RingSurfacePageIndices.pack(packed, count, stride);
        assertArrayEquals(new int[]{54, 6}, unique);
        ByteBuffer expanded = ByteBuffer.allocate(original.length);
        for (int i = 0; i < count; i++) {
            int first = i / page * page;
            int at = (first + unique[i / page]) * stride + (i - first) * Short.BYTES;
            int index = Short.toUnsignedInt(packed.getShort(at));
            expanded.put(packed.slice((first + index) * stride, stride));
        }
        assertArrayEquals(original, expanded.array());
    }

    @Test void preservesUnsignedIndicesAndRespectsTheBufferPosition() {
        int unique = 65_535;
        int stride = RingSurfacePageIndices.STRIDE;
        int count = 2 * unique;
        ByteBuffer data = ByteBuffer.allocate(16 + stride * count).order(ByteOrder.nativeOrder());
        data.putLong(0, -1L);
        data.position(16);
        for (int i = 0; i < count; i++) data.putInt(16 + i * stride, i % unique);
        assertEquals(unique, RingSurfacePageIndices.pack(data, count, stride)[0]);
        int indices = 16 + unique * stride;
        for (int i = 0; i < count; i++) {
            assertEquals(i % unique, Short.toUnsignedInt(data.getShort(indices + i * Short.BYTES)));
        }
        assertEquals(16, data.position());
        assertEquals(-1L, data.getLong(0));
    }

    @Test void writesNativeIndicesAtAnUnalignedPositionWithoutChangingCallerOrderOrPadding() {
        var nativeOrder = ByteOrder.nativeOrder();
        var callerOrder = nativeOrder == ByteOrder.LITTLE_ENDIAN ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        int stride = RingSurfacePageIndices.STRIDE;
        int[] sequence = {0, 1, 2, 0, 2, 3};
        int end = 3 + sequence.length * stride;
        var storage = ByteBuffer.allocateDirect(end + 1).order(nativeOrder);
        storage.put(2, (byte) 65).put(end, (byte) 66);
        // Each corner differs in just one word from the all-zero corner.
        for (int i = 0; i < sequence.length; i++) {
            for (int word = 0; word < 3; word++) {
                storage.putLong(3 + i * stride + word * 8, sequence[i] == word + 1 ? 0xfedcba9876543210L : 0L);
            }
        }
        var view = storage.duplicate().position(3).limit(end).order(callerOrder);
        assertArrayEquals(new int[]{4}, RingSurfacePageIndices.pack(view, sequence.length, stride));
        assertEquals(3, view.position());
        assertEquals(end, view.limit());
        assertEquals(callerOrder, view.order());
        assertEquals(65, storage.get(2));
        assertEquals(66, storage.get(end));
        for (int i = 0; i < sequence.length; i++) {
            int index = Short.toUnsignedInt(storage.getShort(3 + 4 * stride + i * 2));
            assertEquals(sequence[i], index);
            for (int word = 0; word < 3; word++) {
                long expected = sequence[i] == word + 1 ? 0xfedcba9876543210L : 0L;
                assertEquals(expected, storage.getLong(3 + index * stride + word * 8));
            }
        }
    }

    @Test void restoresPartlyCompactedRawPagesAtAnUnalignedOffset() {
        // The small page saves too few vertices. The long page reaches the
        // unsigned index limit after moving many vertices over duplicates.
        for (int count : new int[]{600, 96_000}) {
            int length = count * RingSurfacePageIndices.STRIDE;
            var bytes = ByteBuffer.allocateDirect(length + 14).order(ByteOrder.nativeOrder());
            byte[] original = new byte[bytes.capacity()];
            new java.util.Random(8206).nextBytes(original);
            bytes.put(original).clear();
            int period = count == 600 ? 24 : 4;
            for (int i = 0; i < count; i++) {
                int j = i - i / period;
                int p = 5 + i * RingSurfacePageIndices.STRIDE;
                bytes.putLong(p, j).putLong(p + 8, ~j).putLong(p + 16, 97L * j);
            }
            bytes.get(0, original);
            bytes.position(5).limit(5 + length);
            assertEquals(0, RingSurfacePageIndices.pack(bytes, count, 24)[0]);
            assertEquals(5, bytes.position());
            assertEquals(5 + length, bytes.limit());
            assertEquals(-1, bytes.clear().mismatch(ByteBuffer.wrap(original)));
        }
    }

    @Test void rejectsShortInputBeforeCompactionCanModifyIt() {
        var bytes = ByteBuffer.allocate(239);
        assertThrows(IllegalArgumentException.class, () -> RingSurfacePageIndices.pack(bytes, 10, 24));
    }

    @Test void keepsRawPagesWhenIndexingWouldOverflowOrIncreaseSize() {
        for (int count : new int[]{3, 65_538}) {
            var bytes = ByteBuffer.allocate(count * RingSurfacePageIndices.STRIDE).order(ByteOrder.nativeOrder());
            for (int i = 0; i < count; i++) bytes.putInt(i * RingSurfacePageIndices.STRIDE, i);
            byte[] original = bytes.array().clone();
            assertEquals(0, RingSurfacePageIndices.pack(bytes, count, RingSurfacePageIndices.STRIDE)[0]);
            assertArrayEquals(original, bytes.array());
        }
    }
}

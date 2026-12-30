package dev.ringworld.client.render;

import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED;

/** Worker-side compaction of an already packed POSITION_TEX_COLOR triangle list.
 * Offsets used by layer culling remain offsets in the original triangle order. */
final class RingSurfacePageIndices {
    static final int PAGE_VERTICES = 6 * 24_576;
    static final int STRIDE = 24;
    private static final int MAX_UNIQUE = 65_535;

    private RingSurfacePageIndices() {}

    /** A builder must end on a page boundary before Minecraft's vertex limit.
     * Each page is an independent triangle list with local 16-bit indices. */
    record Batches(int vertices) {
        // Reuse a single 27 MiB raw triangle buffer for the whole mesh.
        static final int PAGES = 8;
        private static final int VERTICES = PAGES * PAGE_VERTICES;

        Batches {
            if (vertices <= 0 || vertices % 3 != 0) throw new IllegalArgumentException("invalid triangle count");
        }

        int batchCount() { return Math.ceilDiv(vertices, VERTICES); }
        int pageCount() { return Math.ceilDiv(vertices, PAGE_VERTICES); }
        int batchVertices(int batch) { return Math.min(VERTICES, vertices - batch * VERTICES); }
        int firstPage(int batch) { return batch * PAGES; }
        int batch(int page) { return page / PAGES; }
        int firstVertexInBatch(int page) { return (page % PAGES) * PAGE_VERTICES; }
    }

    /** Zero denotes a regular non-indexed page. The two streams fit inside the original page. */
    static int[] pack(ByteBuffer data, int vertices, int stride) {
        if (vertices < 0 || (stride == STRIDE && (long)vertices * stride > data.remaining())) {
            throw new IllegalArgumentException("invalid surface vertex count");
        }
        int[] counts = new int[Math.ceilDiv(vertices, PAGE_VERTICES)];
        if (vertices == 0 || stride != STRIDE) return counts;
        ByteBuffer bytes = data.slice().order(ByteOrder.nativeOrder());
        MemorySegment packed = MemorySegment.ofBuffer(bytes);
        int maxUnique = Math.min(vertices, MAX_UNIQUE);
        // Slot zero means empty. A 16-bit slot holds the one-based index of
        // every supported vertex, including the last one (0xffff).
        short[] table = new short[Integer.highestOneBit(maxUnique * 2 - 1) << 1];
        short[] indices = new short[Math.min(vertices, PAGE_VERTICES)];
        for (int page = 0; page < counts.length; page++) {
            int first = page * PAGE_VERTICES;
            int length = Math.min(PAGE_VERTICES, vertices - first);
            Arrays.fill(table, (short) 0);
            int unique = 0;
            int base = first * stride;
            int scanned = 0;
            for (; scanned < length; scanned++) {
                int origin = base + scanned * stride;
                long a = packed.get(JAVA_LONG_UNALIGNED, origin);
                long b = packed.get(JAVA_LONG_UNALIGNED, origin + 8);
                long c = packed.get(JAVA_LONG_UNALIGNED, origin + 16);
                long hash = (a ^ Long.rotateLeft(b, 21) ^ Long.rotateLeft(c, 43)) * 0x9e3779b97f4a7c15L;
                int slot = (int)(hash ^ (hash >>> 32)) & (table.length - 1);
                while (table[slot] != 0) {
                    int previous = base + (Short.toUnsignedInt(table[slot]) - 1) * stride;
                    if (packed.get(JAVA_LONG_UNALIGNED, previous) == a
                            && packed.get(JAVA_LONG_UNALIGNED, previous + 8) == b
                            && packed.get(JAVA_LONG_UNALIGNED, previous + 16) == c) break;
                    slot = (slot + 1) & (table.length - 1);
                }
                if (table[slot] == 0) {
                    if (unique == MAX_UNIQUE) break;
                    // In first-use order the destination cannot pass the current source.
                    int dest = base + unique * stride;
                    packed.set(JAVA_LONG_UNALIGNED, dest, a);
                    packed.set(JAVA_LONG_UNALIGNED, dest + 8, b);
                    packed.set(JAVA_LONG_UNALIGNED, dest + 16, c);
                    table[slot] = (short)++unique;
                }
                indices[scanned] = (short)(Short.toUnsignedInt(table[slot]) - 1);
            }
            if (scanned < length || unique * stride + length * Short.BYTES >= length * stride) {
                // Fall back to the original triangle stream. Restore in reverse:
                // each index refers to a slot at or before its output vertex.
                // Any suffix we did not scan is still in its original place.
                for (int i = scanned - 1; i >= 0; i--) {
                    int src = base + Short.toUnsignedInt(indices[i]) * stride;
                    int dst = base + i * stride;
                    for (int j = 0; j < stride; j += Long.BYTES) {
                        packed.set(JAVA_LONG_UNALIGNED, dst + j, packed.get(JAVA_LONG_UNALIGNED, src + j));
                    }
                }
                continue;
            }
            counts[page] = unique;
            int dest = base + unique * stride;
            bytes.slice(dest, length * Short.BYTES).order(ByteOrder.nativeOrder()).asShortBuffer().put(indices, 0, length);
        }
        return counts;
    }
}

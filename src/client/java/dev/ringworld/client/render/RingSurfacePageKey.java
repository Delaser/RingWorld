package dev.ringworld.client.render;

import java.nio.ByteBuffer;
import com.google.common.hash.HashCode;
import com.google.common.hash.Hashing;

/** Identity of the bytes actually sent to both GPU buffers for one mesh page.
 * The padding after a compacted page is intentionally ignored. */
record RingSurfacePageKey(int count, int unique, int stride, HashCode hash, RingSurfacePageBounds bounds) {
    static RingSurfacePageKey[] compute(ByteBuffer data, int vertices, int[] uniqueCounts) {
        int pageSize = RingSurfacePageIndices.PAGE_VERTICES;
        if (vertices <= 0 || data.remaining() % vertices != 0
                || uniqueCounts.length != Math.ceilDiv(vertices, pageSize)) {
            throw new IllegalArgumentException("invalid packed surface mesh");
        }
        int stride = data.remaining() / vertices;
        var hasher = Hashing.murmur3_128();
        var keys = new RingSurfacePageKey[uniqueCounts.length];
        for (int page = 0; page < keys.length; page++) {
            int first = page * pageSize;
            int count = Math.min(pageSize, vertices - first);
            int unique = uniqueCounts[page];
            int length = unique == 0 ? count * stride : unique * stride + count * Short.BYTES;
            var hash = hasher.hashBytes(data.slice(data.position() + first * stride, length));
            var bounds = RingSurfacePageBounds.read(data.slice(data.position() + first * stride, length),
                    unique == 0 ? count : unique, stride);
            keys[page] = new RingSurfacePageKey(count, unique, stride, hash, bounds);
        }
        return keys;
    }

    /** Unchanged pages belong to the displayed mesh until the instant of publication.
     * Abandoning staging therefore never releases a displayed buffer. */
    static <T> int takeUnchanged(T[] staged, T[] displayed) {
        for (int page = 0; page < staged.length; page++) {
            if (staged[page] == null && (displayed == null || page >= displayed.length || displayed[page] == null)) {
                throw new IllegalStateException("missing staged surface page " + page);
            }
        }
        int reused = 0;
        for (int page = 0; page < staged.length; page++) {
            if (staged[page] == null) {
                staged[page] = displayed[page];
                displayed[page] = null;
                reused++;
            }
        }
        return reused;
    }
}

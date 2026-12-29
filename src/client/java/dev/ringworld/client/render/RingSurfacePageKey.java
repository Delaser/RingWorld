package dev.ringworld.client.render;

import dev.ringworld.world.RingSurfaceMesh;
import dev.ringworld.world.RingSurfacePatch;
import java.nio.ByteBuffer;
import java.util.List;
import com.google.common.hash.HashCode;
import com.google.common.hash.Hashing;

/** Identity of the bytes actually sent to both GPU buffers for one mesh page.
 * The padding after a compacted page is intentionally ignored. */
record RingSurfacePageKey(int count, int unique, int stride, HashCode hash, List<RingSurfacePageBounds> bounds) {
    int uploadBytes() { return uploadBytes(count, unique, stride); }

    private static int uploadBytes(int count, int unique, int stride) {
        return unique == 0 ? count * stride : unique * stride + count * Short.BYTES;
    }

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
            int length = uploadBytes(count, unique, stride);
            var hash = hasher.hashBytes(data.slice(data.position() + first * stride, length));
            var bounds = RingSurfacePageBounds.groups(data.slice(data.position() + first * stride, length),
                    count, unique, stride);
            keys[page] = new RingSurfacePageKey(count, unique, stride, hash, bounds);
        }
        return keys;
    }

    /** Published identities in logical draw order. Only packed pages
     * occupy space in the worker's temporary vertex buffer. */
    record Layout(RingSurfacePatch patch, RingSurfacePageKey[] keys, int vertexCount) {
        static Layout resolve(RingSurfaceMesh.Mesh mesh, RingSurfacePageKey[] packed, Layout displayed) {
            var patch = mesh.patch();
            int retained = patch.skippedPages();
            if (retained == 0) return new Layout(patch, packed, mesh.vertexCount());
            var keys = new RingSurfacePageKey[packed.length + retained];
            int src = 0;
            for (int page = 0; page < keys.length; page++) {
                if (patch.skipsPage(page)) {
                    if (displayed == null || page >= displayed.keys.length
                            || displayed.keys[page].count != Math.min(RingSurfacePageIndices.PAGE_VERTICES,
                                    mesh.vertexCount() - page * RingSurfacePageIndices.PAGE_VERTICES)) {
                        throw new IllegalStateException("missing displayed surface page");
                    }
                    keys[page] = displayed.keys[page];
                } else {
                    keys[page] = packed[src++];
                }
            }
            return new Layout(patch, keys, mesh.vertexCount());
        }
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

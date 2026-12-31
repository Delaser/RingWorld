package dev.ringworld.client.render;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingSurfacePageKeyTest {
    @Test
    void packedPageKeyTracksVertexAndIndexBytesButIgnoresUnusedPadding() {
        int page = RingSurfacePageIndices.PAGE_VERTICES;
        int vertices = page + 6;
        int stride = RingSurfacePageIndices.STRIDE;
        var source = ByteBuffer.allocateDirect(8 + vertices * stride).position(8);
        int[] unique = {44, 0};
        var keys = RingSurfacePageKey.compute(source, vertices, unique);
        assertEquals(44 * stride + page * Short.BYTES, keys[0].uploadBytes());
        assertEquals(6 * stride, keys[1].uploadBytes());
        int firstIndex = 8 + 44 * stride;
        source.put(firstIndex + 2 * page, (byte)42);
        assertArrayEquals(keys, RingSurfacePageKey.compute(source, vertices, unique));
        source.put(firstIndex + 2 * page - 1, (byte)42);
        var changed = RingSurfacePageKey.compute(source, vertices, unique);
        assertNotEquals(keys[0], changed[0]);
        assertEquals(keys[1], changed[1]);
        source.put(8, (byte)11);
        assertNotEquals(changed[0], RingSurfacePageKey.compute(source, vertices, unique)[0]);
        source.put(8 + page * stride, (byte)42);
        assertNotEquals(keys[1], RingSurfacePageKey.compute(source, vertices, unique)[1]);
        assertEquals(8, source.position());
        assertNotEquals(keys[0], RingSurfacePageKey.compute(source, vertices, new int[]{43, 0})[0]);
    }

    @Test
    void identicalVoxelPagesStayLiveUntilAllUploadsFinish() {
        var key = new RingSurfacePageKey(4, 0, 24,
                com.google.common.hash.HashCode.fromInt(71), java.util.List.of());
        var layout = new RingSurfacePageKey.Layout(dev.ringworld.world.RingSurfacePatch.FULL,
                new RingSurfacePageKey[]{key, key}, 12);
        var displayed = new RingSurfaceBuffers(layout);
        // No driver allocation. Equal keys must never dereference a packed
        // source page or attempt an upload.
        var left = new RingSurfaceGpu.MeshPage(null, null);
        var right = new RingSurfaceGpu.MeshPage(null, null);
        displayed.pages[0] = left;
        displayed.pages[1] = right;
        var cancelled = new RingSurfaceBuffers(layout);
        assertFalse(cancelled.uploadNext(null, displayed));
        cancelled.close();
        var replacement = new RingSurfaceBuffers(layout);
        assertFalse(replacement.uploadNext(null, displayed));
        assertNull(replacement.pages[0]);
        assertSame(left, displayed.pages[0]);
        assertSame(right, displayed.pages[1]);
        assertEquals(2, replacement.finish(displayed));
        displayed.close();
        assertSame(left, replacement.pages[0]);
        assertSame(right, replacement.pages[1]);
    }

    @Test
    void onlyPublicationTransfersOwnershipAndMissingPagesLeaveOldSceneIntact() {
        var old = new Object[]{new Object(), new Object(), new Object()};
        var expected = old.clone();
        var staged = new Object[]{null, new Object(), null, null};
        assertThrows(IllegalStateException.class, () -> RingSurfacePageKey.takeUnchanged(staged, old));
        assertArrayEquals(expected, old);
        assertNull(staged[0]);
        staged[3] = new Object();
        assertEquals(2, RingSurfacePageKey.takeUnchanged(staged, old));
        assertSame(expected[0], staged[0]);
        assertSame(expected[2], staged[2]);
        assertNull(old[0]);
        assertNull(old[2]);
        assertSame(expected[1], old[1]);
        assertNotSame(expected[1], staged[1]);
    }
}

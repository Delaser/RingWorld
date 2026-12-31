package dev.ringworld.world;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingCameraWindowsTest {
    @Test
    void movingCameraAcrossHalfPeriodAndBackDoesNotUnloadBodyOrFillGap() {
        var g = new RingGeometry(128, 2048);
        var body = new RingChunkFilter(new ChunkPos(0, 1), 5, g);
        Set<ChunkPos> live = new HashSet<>();
        body.forEach(live::add);
        var bodyOnly = Set.copyOf(live);
        RingChunkFilter before = null;
        for (int center : new int[]{1, 63, 64, 65, 1, -1}) {
            var next = center < 0 ? null : new RingChunkFilter(new ChunkPos(center, 2), 5, g);
            RingChunkFilter.diffWindows(body, before, body, next,
                    pos -> assertTrue(live.add(pos)), pos -> {
                        assertFalse(bodyOnly.contains(pos));
                        assertTrue(live.remove(pos));
                    });
            Set<ChunkPos> expected = new HashSet<>(bodyOnly);
            if (next != null) next.forEach(expected::add);
            assertEquals(expected, live);
            assertFalse(live.contains(new ChunkPos(32, 2)));
            before = next;
        }
        assertEquals(bodyOnly, live);
    }

    @Test
    void expeditedReadyChunksStayWithinTheGrantAndUseBothPeriodicAxes() {
        var eye = new RingChunkFilter(new ChunkPos(63, 2), 8, new RingGeometry(128, 2048));
        assertTrue(eye.nearCamera(new ChunkPos(66, 2)));
        assertFalse(eye.nearCamera(new ChunkPos(67, 2)));
        assertFalse(eye.nearCamera(new ChunkPos(63, 6)));
        var narrow = new RingChunkFilter(new ChunkPos(0, 0), 1, new RingGeometry(128, 2048));
        assertFalse(narrow.nearCamera(new ChunkPos(3, 3)));
        var torus = new RingChunkFilter(new ChunkPos(0, -32), 0, 8, 128, -32, 31, true);
        assertTrue(torus.nearCamera(new ChunkPos(125, 31)));
        assertFalse(torus.nearCamera(new ChunkPos(124, 31)));
        assertFalse(torus.nearCamera(new ChunkPos(127, 28)));
    }
}

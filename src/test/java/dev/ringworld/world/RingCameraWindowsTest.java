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
}

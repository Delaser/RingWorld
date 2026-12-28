package dev.ringworld.world;

import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class RingViewCenterTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    @Test
    void aRemoteCameraDefinesBothCoordinatesAndTheOutgoingCenter() {
        var view = RingChunkFilter.forView(new ChunkPos(-1, 3), 5, RING);
        assertEquals(new ChunkPos(127, 3), view.center());
        assertEquals(127, view.logicalCenterX());
        assertTrue(view.contains(0, 3));
        assertFalse(view.contains(32, 3));
        assertEquals(view, RingChunkFilter.forView(new ChunkPos(127, 3), 5, RING));
    }

    @Test
    void onlyPeriodicAxesFoldWhenTheCameraLeavesTheLayout() {
        var selected = new ChunkPos(257, -65);
        var outer = RingChunkFilter.forView(selected, 5, RING);
        assertEquals(new ChunkPos(1, -65), outer.center());
        var torus = RingChunkFilter.forView(selected, 5, RING.netherTorus());
        assertEquals(new ChunkPos(1, 63), torus.center());
        assertEquals(1, torus.logicalCenterX());
        assertTrue(torus.contains(127, 0));
    }
}

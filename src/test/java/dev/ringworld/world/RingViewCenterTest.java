package dev.ringworld.world;

import net.minecraft.server.level.ChunkTrackingView;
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

    @Test
    void aSlowRemoteViewerGetsItsOwnChunkBeforeTheNearEdgeOfTheGrantedWindow() {
        var body = new ChunkPos(0, 1);
        var camera = new ChunkPos(63, 2);
        var edge = new ChunkPos(55, 2);
        var view = RingChunkFilter.forView(camera, 8, RING);
        assertFalse(view.contains(body));
        assertTrue(view.contains(edge));
        assertTrue(body.distanceSquared(edge) < body.distanceSquared(camera));
        var origin = RingChunkFilter.sendOrigin(view, body);
        assertEquals(0, origin.distanceSquared(camera));
        assertTrue(origin.distanceSquared(edge) > origin.distanceSquared(camera));
    }

    @Test
    void onlyPeriodicWindowsReplaceTheSendOrigin() {
        var body = new ChunkPos(0, 1);
        var camera = new ChunkPos(-1, -65);
        var torus = RingChunkFilter.forView(camera, 8, RING.netherTorus());
        assertEquals(new ChunkPos(127, 63), RingChunkFilter.sendOrigin(torus, body));
        assertEquals(body, RingChunkFilter.sendOrigin(RingChunkFilter.forView(body, 8, RING), body));
        assertSame(body, RingChunkFilter.sendOrigin(ChunkTrackingView.of(camera, 8), body));
        assertSame(body, RingChunkFilter.sendOrigin(ChunkTrackingView.EMPTY, body));
    }

    @Test
    void theTwoNeighboursOfASeamHaveEqualPriority() {
        var view = RingChunkFilter.forView(new ChunkPos(0, 1), 8, RING);
        assertTrue(view.crossesSeam());
        assertEquals(1, view.sendDistance(127, 1));
        assertEquals(view.sendDistance(1, 1), view.sendDistance(127, 1));
        assertEquals(81, view.sendDistance(9, 1));
        assertEquals(36, view.sendDistance(0, -5));
        assertFalse(RingChunkFilter.forView(new ChunkPos(64, 1), 8, RING).crossesSeam());
    }

    @Test
    void theTorusOrdersBothAxesAndCornersUsingTheSameWindow() {
        var torus = RING.netherTorus();
        var view = RingChunkFilter.forView(new ChunkPos(0, 0), 8, torus);
        assertEquals(2, view.sendDistance(127, 63));
        assertEquals(2, view.sendDistance(1, 1));
        var north = RingChunkFilter.forView(new ChunkPos(63, 63), 8, torus);
        assertTrue(north.crossesSeam());
        assertEquals(1, north.sendDistance(63, 0));
        assertFalse(RingChunkFilter.forView(new ChunkPos(63, 31), 8, torus).crossesSeam());
    }
}

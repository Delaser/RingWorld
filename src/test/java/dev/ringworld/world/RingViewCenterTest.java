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
}

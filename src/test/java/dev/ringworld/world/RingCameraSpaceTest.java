package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RingCameraSpaceTest {
    @Test void correctionAndControlUseOppositeViewsOfOneEye() {
        var ring = new RingGeometry(128, 2048);
        assertEquals(-9.5, RingCameraSpace.x(ring, 2038.5, -30.5));
        assertEquals(2038.5, RingCameraSpace.x(ring, -9.5, 2038.5));
        assertEquals(8.5, RingCameraSpace.x(ring, 8.5, -9.5));
        assertEquals(1014.5, RingCameraSpace.z(ring, 1014.5, -9.5));
        assertEquals(-9.5, RingCameraSpace.z(ring.netherTorus(), 1014.5, -9.5));
        assertEquals(-9.5, RingCameraSpace.x(null, -9.5, 2038.5));
        assertEquals(Double.POSITIVE_INFINITY, RingCameraSpace.x(ring, Double.POSITIVE_INFINITY, -9.5));
    }
}

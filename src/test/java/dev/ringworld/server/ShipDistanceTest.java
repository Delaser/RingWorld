package dev.ringworld.server;

import dev.ringworld.world.RingGeometry;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShipDistanceTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    @Test void physicalTargetKeepsFractionalCoordinatesAndHeight() {
        var eye = new Vec3(1.5, 182.5, 51.5);
        var target = new Vec3(2047.75, 182.75, 48.5);
        assertEquals(12.125, RingInteractionReach.measuredDistance(RING, eye, target, eye.distanceToSqr(target)));
        var far = new Vec3(21.5, 182.5, 51.5);
        assertEquals(482.125, RingInteractionReach.measuredDistance(RING, far, target, far.distanceToSqr(target)));
        assertEquals(1e9, RingInteractionReach.measuredDistance(RING, eye, target, 1e9));
    }

    @Test void onlyTorusWrapsSecondAxis() {
        var eye = new Vec3(1, 180, 1);
        var target = new Vec3(2047, 180, 1023);
        double initial = eye.distanceToSqr(target);
        assertEquals(4 + 1022 * 1022, RingInteractionReach.measuredDistance(RING, eye, target, initial));
        assertEquals(8, RingInteractionReach.measuredDistance(RING.netherTorus(), eye, target, initial));
    }
}

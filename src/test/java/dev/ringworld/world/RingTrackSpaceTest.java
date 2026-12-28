package dev.ringworld.world;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RingTrackSpaceTest {
    private static final RingGeometry RING = new RingGeometry(128, 2048);

    @Test void halvesOnEitherSideOfTheJoinHaveOneOwner() {
        for (int half : new int[]{-1, 0, 1, 31, 32, 63, 64, 4095}) {
            int key = RingTrackSpace.canonicalHalf(half, 2048);
            assertTrue(key >= 0 && key < 4096);
            for (int lap = -3; lap <= 3; lap++)
                assertEquals(key, RingTrackSpace.canonicalHalf(half + lap * 4096, 2048));
        }
        assertEquals(4095, RingTrackSpace.canonicalHalf(-1, 2048));
    }

    @Test void railLengthAndMidpointStayLocalInBothDirections() {
        var a = new Vec3(2032, 172, 8.5);
        var b = new Vec3(0, 172, 8.5);
        var east = RingTrackSpace.endpoint(RING, a, b);
        var west = RingTrackSpace.endpoint(RING, b, a);
        assertEquals(16, a.distanceTo(east));
        assertEquals(16, b.distanceTo(west));
        assertEquals(2040, a.lerp(east, .5).x);
        assertEquals(-8, b.lerp(west, .5).x);
        assertSame(b, RingTrackSpace.endpoint(null, a, b));
        assertSame(east, RingTrackSpace.endpoint(RING, a, east));
    }

    @Test void onlyTorusWrapsWidthAndPreservesVerticalOffset() {
        var a = new Vec3(2047.5, 65.125, 1023.5);
        var b = new Vec3(.5, 66.25, .5);
        assertEquals(new Vec3(2048.5, 66.25, .5), RingTrackSpace.endpoint(RING, a, b));
        assertEquals(new Vec3(2048.5, 66.25, 1024.5), RingTrackSpace.endpoint(RING.netherTorus(), a, b));
    }

    @Test void exitFilterKeepsForwardBranchesAndRejectsReversalsAtBothImages() {
        for (int dir : new int[]{1, -1}) {
            for (int location : new int[]{2, 0, -2, 160}) {
                var point = new Vec3(RING.wrapX(location), 170, 12.5);
                var from = new Vec3(RING.wrapX(location - dir * 4), 170, 12.5);
                var incoming = from.vectorTo(RingTrackSpace.endpoint(RING, from, point));
                var straight = new Vec3(RING.wrapX(location + dir * 8), 170, 12.5);
                var left = straight.add(0, 0, -6 * dir);
                var right = straight.add(0, 0, 6 * dir);
                assertTrue(incoming.dot(point.vectorTo(RingTrackSpace.endpoint(RING, point, from))) < 0);
                assertEquals(32, incoming.dot(point.vectorTo(RingTrackSpace.endpoint(RING, point, straight))));
                assertEquals(24, incoming.cross(point.vectorTo(RingTrackSpace.endpoint(RING, point, left))).y);
                assertEquals(-24, incoming.cross(point.vectorTo(RingTrackSpace.endpoint(RING, point, right))).y);
            }
        }
    }

    @Test void wheelCentresAndCouplingsStayLocalWithoutMovingEitherAnchor() {
        var ring = RING.netherTorus();
        for (int dir : new int[]{1, -1}) {
            for (int i = -64; i <= 64; i++) {
                double x = i * .25;
                var lead = new Vec3(ring.wrapX(x + dir), 72, ring.wrapZ(x + dir));
                var tail = new Vec3(ring.wrapX(x - dir), 71, ring.wrapZ(x - dir));
                var near = RingTrackSpace.endpoint(ring, lead, tail);
                assertEquals(9, lead.distanceToSqr(near));
                assertEquals(new Vec3(ring.wrapX(x), 71.5, ring.wrapZ(x)),
                        RingTrackSpace.axleSum(ring, lead.add(near)).scale(.5));
                var other = new Vec3(ring.wrapX(lead.x - 7 * dir), lead.y, lead.z);
                assertEquals(7, lead.distanceTo(RingTrackSpace.endpoint(ring, lead, other)));
                assertSame(other, RingTrackSpace.endpoint(null, lead, other));
            }
        }
        var plain = new Vec3(-10, 4, 17);
        assertSame(plain, RingTrackSpace.axleSum(null, plain));
    }

    @Test void stationWalkReachesTheNodeAcrossAFullSixteenBlockSpan() {
        for (int dir : new int[]{1, -1}) {
            for (int start = -16; start <= 16; start++) {
                Vec3 from = new Vec3(RING.wrapX(start + .5), 172, 8.5);
                double distance = 0;
                for (int i = 0; i <= 16; i++) {
                    var next = new Vec3(RING.wrapX(start + .5 + dir * (i + .5)), from.y, from.z);
                    var step = RingTrackSpace.endpoint(RING, from, next).subtract(from);
                    assertEquals(dir, step.normalize().x);
                    distance += step.length();
                    from = next;
                }
                assertEquals(16.5, distance);
            }
        }
    }
}

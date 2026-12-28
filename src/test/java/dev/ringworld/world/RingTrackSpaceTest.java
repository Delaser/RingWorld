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

    @Test void bothCollisionSegmentsAndTheirSeparationStayLocal() {
        for (var geometry : new RingGeometry[]{RING, RING.netherTorus()}) {
            for (int sign : new int[]{1, -1}) {
                boolean z = geometry.toroidal();
                var start = z ? new Vec3(40, 73, geometry.wrapZ(-3 * sign))
                              : new Vec3(geometry.wrapX(-3 * sign), 73, 8);
                var end = z ? new Vec3(40, 73, geometry.wrapZ(3 * sign))
                            : new Vec3(geometry.wrapX(3 * sign), 73, 8);
                var lead = z ? new Vec3(37, 73, geometry.wrapZ(sign)) : new Vec3(geometry.wrapX(sign), 73, 5);
                var tail = z ? lead.add(6, 0, 0) : lead.add(0, 0, 6);
                var localEnd = RingTrackSpace.endpoint(geometry, start, end);
                var peer = RingTrackSpace.endpoint(geometry, start, lead);
                var other = RingTrackSpace.endpoint(geometry, peer, tail);
                assertEquals(6, start.distanceTo(localEnd));
                assertEquals(25, start.distanceToSqr(peer));
                assertEquals(0.0, peer.lerp(other, .5).distanceTo(start.lerp(localEnd, 2.0 / 3.0)), 1.e-9);
                // Reverse the query so the other train spans the seam.
                var first = RingTrackSpace.endpoint(geometry, lead, start);
                var second = RingTrackSpace.endpoint(geometry, first, end);
                assertEquals(0.0, lead.lerp(tail, .5).distanceTo(first.lerp(second, 2.0 / 3.0)), 1.e-9);
            }
        }
    }

    @Test void oppositeCarriageCannotStretchAcrossTheCaller() {
        var torus = RING.netherTorus();
        var origin = new Vec3(0, 73, 0);
        for (int sign : new int[]{1, -1}) {
            var a = new Vec3(1024 - 3 * sign, 73, 512 - 3 * sign);
            var b = new Vec3(1024 + 3 * sign, 73, 512 + 3 * sign);
            var first = RingTrackSpace.endpoint(torus, origin, a);
            var second = RingTrackSpace.endpoint(torus, first, b);
            assertEquals(72, first.distanceToSqr(second));
            assertEquals(1024, Math.abs(first.lerp(second, .5).x));
            assertEquals(512, Math.abs(first.lerp(second, .5).z));
        }
    }
}

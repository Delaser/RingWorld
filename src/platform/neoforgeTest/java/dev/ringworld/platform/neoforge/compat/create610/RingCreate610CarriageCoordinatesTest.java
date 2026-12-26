package dev.ringworld.platform.neoforge.compat.create610;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTrackCompatibilitySchema;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class RingCreate610CarriageCoordinatesTest {
    private static final RingTrackCompatibilitySchema SCHEMA =
            new RingTrackCompatibilitySchema(1, 2_048, "6.0.10");

    @Test
    void wheelHeadingStaysContinuousDuringBothDirectionsOfTravel() {
        // The trailing contact crossed last on the outward run and first on return.
        // At x=-0.58 native X subtraction yielded -2046 instead of +2.
        double[] positions = {-1.2925, -.58, .155, .89, 1.625};
        for (int i = 0; i < positions.length * 2; i++) {
            double x = positions[i < positions.length ? i : positions.length * 2 - 1 - i];
            Vec3 lead = new Vec3((x + 1 + 2048) % 2048, 120, 72.5);
            Vec3 tail = new Vec3((x - 1 + 2048) % 2048, 120, 72.5);
            Vec3 axle = lead.subtract(RingCreate610CarriageCoordinates.nearestImage(tail, lead, SCHEMA));
            assertEquals(2, axle.x, 1e-10);
            assertEquals(0, Math.atan2(axle.z, axle.x), 1e-10);
        }
    }

    @Test
    void inclinedDiagonalWheelOrientationMatchesAwayFromSeamInEitherFacing() {
        Vec3 low = new Vec3(2047.25, 120, 72);
        Vec3 high = new Vec3(.75, 120.5, 73);
        for (boolean reverse : new boolean[]{true, false}) {
            Vec3 lead = reverse ? low : high;
            Vec3 tail = reverse ? high : low;
            Vec3 axle = lead.subtract(RingCreate610CarriageCoordinates.nearestImage(tail, lead, SCHEMA));
            assertEquals(new Vec3(1.5, .5, 1).scale(reverse ? -1 : 1), axle);
        }
    }

    @Test
    void normalWheelRelationshipIsUnchanged() {
        Vec3 first = new Vec3(400.5, 120.0, 72.5);
        Vec3 second = new Vec3(405.5, 120.0, 72.5);
        assertSame(second, RingCreate610CarriageCoordinates.nearestImage(
                second, first, SCHEMA));
        assertEquals(5.0, RingCreate610CarriageCoordinates.distance(first, second, SCHEMA));
        assertEquals(new Vec3(403.0, 120.0, 72.5),
                RingCreate610CarriageCoordinates.canonicalMidpoint(first, second, SCHEMA));
    }

    @Test
    void positiveSeamUsesLocalWheelDistanceAndCanonicalMidpoint() {
        Vec3 first = new Vec3(2_044.5, 120.0, 72.5);
        Vec3 second = new Vec3(1.5, 120.0, 72.5);
        assertEquals(new Vec3(2_049.5, 120.0, 72.5),
                RingCreate610CarriageCoordinates.nearestImage(second, first, SCHEMA));
        assertEquals(5.0, RingCreate610CarriageCoordinates.distance(first, second, SCHEMA));
        assertEquals(new Vec3(2_047.0, 120.0, 72.5),
                RingCreate610CarriageCoordinates.canonicalMidpoint(first, second, SCHEMA));
    }

    @Test
    void negativeSeamUsesLocalWheelDistanceAndCanonicalMidpoint() {
        Vec3 first = new Vec3(3.5, 120.0, 72.5);
        Vec3 second = new Vec3(2_046.5, 120.0, 72.5);
        assertEquals(new Vec3(-1.5, 120.0, 72.5),
                RingCreate610CarriageCoordinates.nearestImage(second, first, SCHEMA));
        assertEquals(5.0, RingCreate610CarriageCoordinates.distance(first, second, SCHEMA));
        assertEquals(new Vec3(1.0, 120.0, 72.5),
                RingCreate610CarriageCoordinates.canonicalMidpoint(first, second, SCHEMA));
    }

    @Test
    void midpointWrapsBackIntoCanonicalOwnership() {
        assertEquals(new Vec3(1.0, 120.0, 72.5),
                RingCreate610CarriageCoordinates.canonicalMidpoint(
                        new Vec3(2_047.0, 120.0, 72.5),
                        new Vec3(3.0, 120.0, 72.5), SCHEMA));
    }

    @Test
    void normalCarriageSpacingSquaredIsUnchanged() {
        assertEquals(81.0, RingCreate610CarriageCoordinates.distanceSquared(
                new Vec3(400.5, 120.0, 72.5),
                new Vec3(391.5, 120.0, 72.5), SCHEMA));
    }

    @Test
    void positiveSeamCarriageSpacingSquaredUsesNearestImage() {
        assertEquals(81.0, RingCreate610CarriageCoordinates.distanceSquared(
                new Vec3(2.5, 120.0, 72.5),
                new Vec3(2_041.5, 120.0, 72.5), SCHEMA));
    }

    @Test
    void negativeSeamCarriageSpacingSquaredUsesNearestImage() {
        assertEquals(81.0, RingCreate610CarriageCoordinates.distanceSquared(
                new Vec3(2_045.5, 120.0, 72.5),
                new Vec3(6.5, 120.0, 72.5), SCHEMA));
    }

    @Test
    void couplingAnchorsUseOnePositiveSeamImage() {
        RingGeometry geometry = new RingGeometry(128, 2_048);
        Vec3 camera = new Vec3(2_050.0, 122.0, 76.0);
        Vec3 first = RingCreate610CarriageCoordinates.couplingAnchorNearCamera(
                new Vec3(2.5, 120.0, 72.5), camera, geometry);
        Vec3 second = RingCreate610CarriageCoordinates.couplingAnchorNearCamera(
                new Vec3(2_041.5, 120.0, 72.5), camera, geometry);
        assertEquals(new Vec3(2_050.5, 120.0, 72.5), first);
        assertEquals(new Vec3(2_041.5, 120.0, 72.5), second);
        assertEquals(9.0, first.distanceTo(second));
    }

    @Test
    void couplingAnchorsUseOneNegativeSeamImage() {
        var anchors = RingCreate610CarriageCoordinates.couplingAnchors(
                new Vec3(2_045.5, 120.0, 72.5),
                new Vec3(6.5, 120.0, 72.5),
                new Vec3(-6.0, 122.0, 76.0), new RingGeometry(128, 2_048));
        assertEquals(new Vec3(-2.5, 120.0, 72.5), anchors.first());
        assertEquals(new Vec3(6.5, 120.0, 72.5), anchors.second());
        assertEquals(9.0, anchors.first().distanceTo(anchors.second()));
    }

    @Test
    void couplingAnchorsRejectMalformedInputs() {
        assertThrows(IllegalStateException.class,
                () -> RingCreate610CarriageCoordinates.couplingAnchors(
                        new Vec3(Double.NaN, 120.0, 72.5),
                        new Vec3(6.5, 120.0, 72.5), Vec3.ZERO,
                        new RingGeometry(128, 2_048)));
        assertThrows(IllegalStateException.class,
                () -> RingCreate610CarriageCoordinates.couplingAnchors(
                        Vec3.ZERO, Vec3.ZERO, Vec3.ZERO, null));
    }

    @Test
    void exitFilterKeepsForwardBranchesAndRejectsReversalsAtBothImages() {
        var ring = new RingGeometry(128, 2_048);
        for (int dir : new int[]{1, -1}) {
            for (int location : new int[]{2, 0, -2, 160}) {
                var point = new Vec3(ring.wrapX(location), 170, 12.5);
                var from = new Vec3(ring.wrapX(location - dir * 4), 170, 12.5);
                var incoming = from.vectorTo(RingCreate610CarriageCoordinates.pointNear(point, from, ring));
                var straight = new Vec3(ring.wrapX(location + dir * 8), 170, 12.5);
                var left = straight.add(0, 0, -6 * dir);
                var right = straight.add(0, 0, 6 * dir);
                assertTrue(incoming.dot(point.vectorTo(RingCreate610CarriageCoordinates.pointNear(from, point, ring))) < 0);
                assertEquals(32, incoming.dot(point.vectorTo(RingCreate610CarriageCoordinates.pointNear(straight, point, ring))));
                assertEquals(24, incoming.cross(point.vectorTo(RingCreate610CarriageCoordinates.pointNear(left, point, ring))).y);
                assertEquals(-24, incoming.cross(point.vectorTo(RingCreate610CarriageCoordinates.pointNear(right, point, ring))).y);
            }
        }
    }
}

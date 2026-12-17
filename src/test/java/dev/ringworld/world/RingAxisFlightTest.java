package dev.ringworld.world;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingAxisFlightTest {
    @Test void arrivingRemoteUsesObserversImageWithoutSnappingOrdinarySeamSteps() {
        var ring = new RingGeometry(128, 2048);
        assertEquals(-511.5, RingAxisFlight.remoteArrivalX(ring, -511.5, 512.5, 1536.5));
        assertEquals(512.5, RingAxisFlight.remoteArrivalX(ring, 510, 1536.5, 512.5));
        assertEquals(2560.5, RingAxisFlight.remoteArrivalX(ring, 2560, 1536, 512.5));
        assertTrue(Double.isNaN(RingAxisFlight.remoteArrivalX(ring, -1, -0.5, 0.5)));
        assertTrue(Double.isNaN(RingAxisFlight.remoteArrivalX(ring, 2049, 2048.5, 2047.5)));
    }

    @Test void glidingRotationIsFiniteEvenWhenTheNormalizedDotRoundsOutsideTheUnitInterval() {
        double look = 0.4053289592266083;
        double motion = 0.1505;
        double normalized = look * motion / Math.sqrt((look * look) * (motion * motion));
        assertTrue(Double.isNaN(Math.acos(normalized)));
        assertEquals(0.0, Math.acos(RingAxisFlight.glideCosine(normalized)));
        assertEquals(Math.PI, Math.acos(RingAxisFlight.glideCosine(-normalized)));
        for (double valid : new double[]{-1, -0.75, 0, 0.75, 1}) {
            assertEquals(valid, RingAxisFlight.glideCosine(valid));
        }
    }

    private static Quaternionf view(RingGeometry g, double x, float yaw, float pitch, float roll) {
        return new Quaternionf().rotationZ((float)g.angleAt(x)).mul(new Quaternionf()
                .rotationYXZ((float)Math.PI - (float)Math.toRadians(yaw),
                        -(float)Math.toRadians(pitch), roll)).normalize();
    }

    @Test void preservesFullCameraFrameIncludingRollAtBothPolesAndObliqueAngles() {
        for (int length : new int[]{2048, 4096, 16384, 32768}) {
            var g = new RingGeometry(128, length);
            for (double x : new double[]{0, -0.5, 512.25, length / 2.0, length - 0.1}) {
                for (int pitch = -90; pitch <= 90; pitch += 1) for (int yaw = -180; yaw <= 180; yaw += 15) {
                    float offset = RingAxisFlight.poleOffset(pitch);
                    var a = view(g, x, yaw, pitch, 0);
                    var b = view(g, x + length / 2.0, offset - yaw, -pitch,
                            offset == 0 ? (float)Math.PI : 0f);
                    assertEquals(1f, Math.abs(a.dot(b)), 0.000001f);
                }
            }
        }
    }

    @Test void eyePathStaysContinuousAtEveryPartialTickAndMotionRoundTrips() {
        var g = new RingGeometry(128, 2048);
        double c = g.physicalCenterY();
        for (double height : new double[]{0.4, 1.62}) {
            double pivot = c - height;
            var a = new Vec3(2047.75, pivot - 1, 15);
            var b = new Vec3(2048.75, pivot + 0.3, 15.5);
            var ma = RingAxisFlight.mirror(a, -1024, pivot);
            var mb = RingAxisFlight.mirror(b, -1024, pivot);
            for (int i = 0; i <= 100; ++i) {
                var old = a.lerp(b, i / 100.0);
                var mapped = ma.lerp(mb, i / 100.0);
                var before = g.toPhysical(old.x, old.y + height, old.z);
                var after = g.toPhysical(mapped.x, mapped.y + height, mapped.z);
                assertEquals(0, before.distanceTo(after), 1e-9);
            }
            assertEquals(0, a.distanceTo(RingAxisFlight.mirror(ma, 1024, pivot)), 1e-9);
        }
        var speed = new Vec3(0.15, 1.7, -0.05);
        assertEquals(speed, RingAxisFlight.velocity(RingAxisFlight.velocity(speed)));
        assertEquals(speed.length(), RingAxisFlight.velocity(speed).length());
    }

    @Test void onlyAscendingStepsCrossAndLegacyLowCeilingsStayUntouched() {
        var g = new RingGeometry(128, 2048);
        double c = g.physicalCenterY();
        assertFalse(RingAxisFlight.crossing(g.netherTorus(), 319, c - 0.4, c));
        assertTrue(RingAxisFlight.crossing(g, 319, c - 0.4, c));
        assertFalse(RingAxisFlight.crossing(g, 319, c, c + 1));
        assertFalse(RingAxisFlight.crossing(g, 319, c + 1, c - 1));
        assertFalse(RingAxisFlight.crossing(g, 319, c - 35, c + 1));
        assertFalse(RingAxisFlight.crossing(g, c - 10, c - 1, c + 1));
    }
}

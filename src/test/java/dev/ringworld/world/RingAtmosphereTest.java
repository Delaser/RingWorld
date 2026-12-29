package dev.ringworld.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RingAtmosphereTest {
    private static final RingGeometry SMALL = new RingGeometry(128, 2048);
    private static float sample(RingGeometry ring, double y, double z, double forwardZ) {
        return RingAtmosphere.exposure(ring, 96, 5, y, z, forwardZ);
    }

    @Test
    void ascentIsReversibleAndCompletesBeforeTheAxis() {
        for (int period : new int[]{1024, 2048, 16384, 32768}) {
            RingGeometry ring = new RingGeometry(128, period);
            double axis = ring.physicalCenterY();
            assertEquals(0, sample(ring, 64, 0, 1));
            assertEquals(1, sample(ring, axis - 1, 0, 0));
            float previous = 0;
            for (double y = 64; y < axis; y += 0.5) {
                float next = sample(ring, y, 0, 1);
                assertTrue(next >= previous && next <= 1 && next - previous < 0.017);
                assertEquals(next, sample(ring, y, 0, -1));
                previous = next;
            }
        }
    }

    @Test
    void wallsFaceInOppositeDirectionsWithoutAChangeAtTheCentre() {
        for (int sign : new int[]{-1, 1}) {
            assertEquals(1, sample(SMALL, 97.6, sign * 61, sign));
            assertEquals(0, sample(SMALL, 97.6, sign * 61, -sign));
            assertEquals(0, sample(SMALL, 97.6, sign * 61, 0));
            assertEquals(0, sample(SMALL, 89, sign * 61, sign));
            assertEquals(0, sample(SMALL, 100, sign * 40, sign));
            assertEquals(1, sample(SMALL, 64, sign * 90, -sign));
            assertEquals(0.5, sample(SMALL, 97.6, sign * 53, sign), 1e-6);
            assertEquals(0.5, sample(SMALL, 97.6, sign * 60, sign * 0.485), 1e-6);
        }
    }

    @Test
    void outwardFadeRemainsContinuousAtTheOuterEdge() {
        float prior = 0;
        for (double z = 40; z <= 96; z += 0.01) {
            float next = sample(SMALL, 96, z, 0.8);
            assertTrue(next >= prior && next - prior < .002);
            prior = next;
        }
    }

    @Test
    void unsupportedWorldsOrMissingWallsLeaveTheViewAlone() {
        assertEquals(0, sample(null, 450, 62, 1));
        assertEquals(0, sample(SMALL.netherTorus(), 500, 60, 1));
        assertEquals(0, RingAtmosphere.exposure(SMALL, 96, 0, 98, 61, 1));
        assertEquals(0, sample(SMALL, Double.NaN, 60, 1));
    }
}

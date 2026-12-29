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
            assertEquals(0.8f, sample(SMALL, 97.6, sign * 61, -sign));
            assertEquals(0.8f, sample(SMALL, 97.6, sign * 61, 0));
            assertEquals(0, sample(SMALL, 80, sign * 61, sign));
            assertEquals(0, sample(SMALL, 100, sign * 40, sign));
            assertEquals(1, sample(SMALL, 64, sign * 90, -sign));
            assertEquals(0.5, sample(SMALL, 97.6, sign * 53, sign), 1e-6);
            assertEquals(0.9, sample(SMALL, 97.6, sign * 60, sign * 0.485), 1e-6);
        }
    }

    @Test
    void sameFractionOfExposedWallGivesSameSkyOnBothRims() {
        for (int height : new int[]{144, 160, 192, 256, 320}) {
            int top = -64 + height;
            double rise = top - RingGeometry.SURFACE_Y;
            // Keep the independent high-altitude fade out of this comparison.
            RingGeometry wide = new RingGeometry(512, 32768);
            for (int sign : new int[]{-1, 1}) {
                int z = sign * 254;
                assertEquals(0, RingAtmosphere.exposure(wide, top, 5, top - rise / 2, z, sign));
                assertEquals(0.4f, RingAtmosphere.exposure(wide, top, 5, top - rise / 4, z, -sign));
                assertEquals(0.8f, RingAtmosphere.exposure(wide, top, 5, top, z, -sign));
                assertEquals(0.8f, RingAtmosphere.exposure(wide, top, 5, top + 1.62, z, 0));
                assertEquals(1, RingAtmosphere.exposure(wide, top, 5, top + 1.62, z, sign));
            }
        }
        assertEquals(0.8f, RingAtmosphere.exposure(SMALL, 96, 5, 96, 61, 0));
        assertEquals(0, RingAtmosphere.exposure(SMALL, 128, 5, 96, 61, 0));
    }

    @Test
    void turningBackKeepsStarsAndNeverDimsAnAlreadyExposedSky() {
        for (int sign : new int[]{-1, 1}) {
            float prev = 0.8f;
            for (int i = -100; i <= 100; i++) {
                float value = sample(SMALL, 97.62, sign * 61, sign * i / 100.0);
                assertTrue(value >= prev && value - prev < 0.004 && value <= 1);
                prev = value;
            }
            assertEquals(1, prev);
            RingGeometry large = new RingGeometry(128, 32768);
            float atTop = RingAtmosphere.exposure(large, 312, 5, 313.62, sign * 61, -sign);
            assertTrue(atTop > 0.8f && atTop < 1);
            assertEquals(1, RingAtmosphere.exposure(SMALL, 312, 5, 313.62, sign * 61, -sign));
        }
    }

    @Test
    void lowWallsStillFadeAndDistantCamerasKeepTheirOrdinaryAltitudeCurve() {
        for (int top : new int[]{-32, 64, 66}) {
            assertEquals(0, RingAtmosphere.exposure(SMALL, top, 2, top - 4, 63, 1));
            assertEquals(0.4f, RingAtmosphere.exposure(SMALL, top, 2, top - 2, 63, -1));
            assertEquals(0.8f, RingAtmosphere.exposure(SMALL, top, 2, top, 63, -1));
        }
        for (int y = 64; y < 360; y++) {
            assertEquals(RingAtmosphere.exposure(SMALL, 96, 0, y, 0, 0),
                    RingAtmosphere.exposure(SMALL, 192, 5, y, 0, 1));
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

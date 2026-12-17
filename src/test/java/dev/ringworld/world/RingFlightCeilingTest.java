package dev.ringworld.world;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingFlightCeilingTest {
    private final RingGeometry ring = new RingGeometry(128, 2048);
    private final double top = RingFlightCeiling.top(ring);

    @Test void noEffectBelowApproachOrOnDescent() {
        assertEquals(0, RingFlightCeiling.correction(ring, 160, 50, 0.05));
        assertEquals(0, RingFlightCeiling.correction(ring, top + 1, -8, 0.05));
        assertEquals(0, RingFlightCeiling.correction(ring, top, 0, 0.05));
        assertEquals(0, RingFlightCeiling.correction(ring.netherTorus(), top, 5, 0.05));
        assertEquals(0, RingFlightCeiling.correction(ring, Double.NaN, 5, 0.05));
        assertEquals(0, RingFlightCeiling.correction(ring, top, 5, 0.0));
    }

    @Test void lateLiftCannotAccumulateAboveCap() {
        double height = top - 4.25;
        for (int tick = 0; tick < 600; tick++) {
            double rise = 0.07;
            height += rise;
            height -= RingFlightCeiling.overshoot(ring, height, rise);
            assertTrue(height <= top);
        }
        assertEquals(top, height, 1e-8);
        assertEquals(0.018, RingFlightCeiling.overshoot(ring, top + 0.018, 0.001), 1e-10);
        assertEquals(0.01, RingFlightCeiling.overshoot(ring, top + 50, 0.01));
        assertEquals(0, RingFlightCeiling.overshoot(ring, top + 50, -1));
        assertEquals(0, RingFlightCeiling.overshoot(ring, top + 50, 0));
        assertEquals(0, RingFlightCeiling.overshoot(ring, Double.NaN, 1));
        assertEquals(0, RingFlightCeiling.overshoot(ring.netherTorus(), top, 1));
    }

    @Test void brakingUsesTheHighestPartOfTheBody() {
        assertEquals(-16, RingFlightCeiling.correction(ring, top - 2, 20, 0.05));
        assertEquals(-20, RingFlightCeiling.correction(ring, top + 1, 20, 0.05));
        for (double step : new double[]{0.005, 0.05, 0.2, 1.0}) {
            double y = top - 48;
            for (int n = 0; n < 2000; n++) {
                double speed = 80 + RingFlightCeiling.correction(ring, y, 80, step);
                assertTrue(speed >= 0);
                y += speed * step;
                assertTrue(y <= top);
            }
            assertEquals(top, y, 1e-5);
        }
    }
}

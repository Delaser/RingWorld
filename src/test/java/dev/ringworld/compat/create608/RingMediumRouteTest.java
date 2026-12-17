package dev.ringworld.compat.create608;

import static org.junit.jupiter.api.Assertions.*;

import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

class RingMediumRouteTest {
    @Test
    void followsMovingWaterlineAndClosesAroundProtectedTrack() {
        IntBinaryOperator water = (x,z) -> z < 40 * Math.sin(x*Math.PI/2048) - 12 ? 15 : 0;
        var bends = RingMediumRoute.survey((x,z) -> water.applyAsInt(x,z)>0 ? 62 : 83, water);
        int last = -12;
        int previous = 0;
        int min = last, max = last;
        for (int[] bend : bends) {
            assertTrue(bend[0] >= previous + 64);
            assertTrue(bend[0] < RingMediumRoute.LENGTH-128);
            assertEquals(8,Math.abs(bend[1]-last));
            int x = bend[0] % RingMediumRoute.LEG;
            assertTrue(x < 64 || x > 192);
            assertTrue(x < 640 || x > 768);
            assertTrue(bend[1] >= -84 && bend[1] <= 60);
            last = bend[1];
            previous = bend[0];
            min = Math.min(min,last);
            max = Math.max(max,last);
        }
        assertTrue(min < -28 && max > 4);
        assertEquals(-12,last);
    }

    @Test
    void levelOpenWaterNeedsNoArtificialZigzags() {
        assertEquals(0,RingMediumRoute.survey((x,z)->62,(x,z)->15).length);
    }

    @Test
    void cameraMatchesAcrossEveryStationAndTheSeam() {
        for (int x=-192; x<=RingMediumRoute.LENGTH+192; x++) {
            double theta = RingMediumRoute.angle(x);
            assertEquals(theta + 8*360, RingMediumRoute.angle(x+RingMediumRoute.LENGTH), 1e-8);
            assertEquals(RingMediumRoute.elevation(x),
                    RingMediumRoute.elevation(x+RingMediumRoute.LENGTH), 1e-8);
            assertTrue(Math.abs(theta - RingMediumRoute.angle(x-.5))<.3);
        }
    }
}

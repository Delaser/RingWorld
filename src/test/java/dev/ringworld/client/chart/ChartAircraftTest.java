package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChartAircraftTest {
    @Test
    void observerKeepsTheSameNextStepAndVelocityThroughARebase() {
        var original = new ChartMotion(-1.5, 3.25, -4.5, 2.5, -4.8125, 2.25);
        var plane = original;
        int steps = 9;
        double step = (plane.x() - plane.lastX()) / steps;
        for (int sign : new int[]{1, -1}) {
            plane = plane.shift(new RingChartShift(sign * 106496, -sign * 53248), steps, 156, 156);
            assertEquals(step, (plane.x() - plane.lastX()) / steps);
            assertEquals(.75, plane.z() - plane.lastZ());
            assertEquals(.3125, plane.lastX() - plane.secondLastX());
            assertEquals(.25, plane.lastZ() - plane.secondLastZ());
            if (sign > 0) assertEquals(106494.5, plane.x());
        }
        assertEquals(original, plane);
    }

    @Test
    void aNewPlaneKeepsItsEmptyHistoryAndIdleTarget() {
        var plane = new ChartMotion(0, 0, 0, 0, 0, 0);
        assertEquals(new ChartMotion(0, 0, 2048, 1024, 0, 0),
                plane.shift(new RingChartShift(2048, 1024), 0, 160, 0));
    }
}

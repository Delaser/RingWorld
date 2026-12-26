package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChartAircraftTest {
    @Test
    void observerKeepsTheSameNextStepAndVelocityThroughARebase() {
        var plane = new ChartAircraftMixin() {};
        plane.interpolationSteps = 9;
        plane.x = -1.5;
        plane.z = 3.25;
        plane.lastX = -4.5;
        plane.lastZ = 2.5;
        plane.secondLastX = -4.8125;
        plane.secondLastZ = 2.25;
        plane.lastY = plane.secondLastY = 156;
        double step = (plane.x - plane.lastX) / plane.interpolationSteps;
        for (int sign : new int[]{1, -1}) {
            var shift = new RingChartShift(sign * 106496, -sign * 53248);
            ChartParticipant.shift(plane, shift);
            assertEquals(step, (plane.x - plane.lastX) / plane.interpolationSteps);
            assertEquals(.75, plane.z - plane.lastZ);
            assertEquals(.3125, plane.lastX - plane.secondLastX);
            assertEquals(.25, plane.lastZ - plane.secondLastZ);
            assertEquals(156, plane.lastY);
            assertEquals(9, plane.interpolationSteps);
            if (sign > 0) assertEquals(106494.5, plane.x);
        }
        assertEquals(-1.5, plane.x);
        assertEquals(3.25, plane.z);
    }

    @Test
    void aNewPlaneKeepsItsEmptyHistoryAndIdleTarget() {
        var plane = new ChartAircraftMixin() {};
        plane.lastY = 160;
        ChartParticipant.shift(plane, new RingChartShift(2048, 1024));
        assertEquals(0, plane.x);
        assertEquals(0, plane.z);
        assertEquals(2048, plane.lastX);
        assertEquals(1024, plane.lastZ);
        assertEquals(0, plane.secondLastX);
        assertEquals(0, plane.secondLastZ);
    }
}

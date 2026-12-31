package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;
import dev.ringworld.world.RingGeometry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChartCloudsTest {
    @Test void shiftChangesNeitherTextureCellNorFractionOnEitherSideOfTheSeam() {
        var g = new RingGeometry(128, 2048);
        for (int grid : new int[]{1, 17, 49}) {
            for (double before : new double[]{-210944.125, 210944.25}) {
                int dx = RingChartShift.plan(g, before, 0, grid).dx();
                assertNotEquals(0, dx);
                ChartClouds after = () -> dx;
                for (double wind : new double[]{0, 0.125, 31.5}) {
                    double a = (before + wind) / 12;
                    double b = (after.ringworld$cloudX(before + dx) + wind) / 12;
                    assertEquals(a, b);
                    assertEquals(before - 0.25, after.ringworld$cloudX(before + dx - 0.25));
                }
            }
        }
    }

    @Test void accumulatedOffsetsAreLongAndOnlyLiveOnTheShiftedLevel() {
        long offset = 65536L * 65537;
        ChartClouds first = () -> offset;
        ChartClouds second = () -> 0;
        assertEquals(-offset - 1.25, first.ringworld$cloudX(-1.25));
        assertEquals(-1.25, second.ringworld$cloudX(-1.25));
    }
}

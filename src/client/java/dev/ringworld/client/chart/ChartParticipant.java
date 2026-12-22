package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;

/** Client-thread state that uses presentation positions. Never applied to the server level. */
public interface ChartParticipant {
    void ringworld$shiftChart(RingChartShift shift);

    static void shift(Object owner, RingChartShift shift) {
        if (owner instanceof ChartParticipant participant) participant.ringworld$shiftChart(shift);
    }
}

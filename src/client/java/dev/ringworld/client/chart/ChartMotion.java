package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;

/** Translate an active interpolation target and position history as one unit. */
public record ChartMotion(double x, double z, double lastX, double lastZ, double secondLastX, double secondLastZ) {
    public ChartMotion shift(RingChartShift shift, int interpolationSteps, double lastY, double secondLastY) {
        // This history format uses a zero triple for an unwritten sample.
        boolean last = lastX != 0 || lastY != 0 || lastZ != 0;
        boolean second = secondLastX != 0 || secondLastY != 0 || secondLastZ != 0;
        return new ChartMotion(
                interpolationSteps > 0 ? x + shift.dx() : x,
                interpolationSteps > 0 ? z + shift.dz() : z,
                last ? lastX + shift.dx() : lastX,
                last ? lastZ + shift.dz() : lastZ,
                second ? secondLastX + shift.dx() : secondLastX,
                second ? secondLastZ + shift.dz() : secondLastZ);
    }
}

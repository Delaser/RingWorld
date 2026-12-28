package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/**
 * The aircraft owns a separate remote lerp destination and two position
 * samples used to derive speed. Translate all three in the same client tick.
 * No packet, server coordinates, interpolation count or vehicle input changes.
 */
@Pseudo
@Mixin(targets = "immersive_aircraft.entity.VehicleEntity", remap = false)
abstract class ChartAircraftMixin implements ChartParticipant {
    @Shadow protected int interpolationSteps;
    @Shadow protected double x;
    @Shadow protected double z;
    @Shadow public double lastX;
    @Shadow public double lastY;
    @Shadow public double lastZ;
    @Shadow public double secondLastX;
    @Shadow public double secondLastY;
    @Shadow public double secondLastZ;

    @Override
    public void ringworld$shiftChart(RingChartShift shift) {
        if (interpolationSteps > 0) {
            x += shift.dx();
            z += shift.dz();
        }
        // The vehicle uses (0, 0, 0) as the uninitialized history sentinel.
        if (lastX != 0 || lastY != 0 || lastZ != 0) {
            lastX += shift.dx();
            lastZ += shift.dz();
        }
        if (secondLastX != 0 || secondLastY != 0 || secondLastZ != 0) {
            secondLastX += shift.dx();
            secondLastZ += shift.dz();
        }
    }
}

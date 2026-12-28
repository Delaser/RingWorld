package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartMotion;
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
        var motion = new ChartMotion(x, z, lastX, lastZ, secondLastX, secondLastZ)
                .shift(shift, interpolationSteps, lastY, secondLastY);
        x = motion.x();
        z = motion.z();
        lastX = motion.lastX();
        lastZ = motion.lastZ();
        secondLastX = motion.secondLastX();
        secondLastZ = motion.secondLastZ();
    }
}

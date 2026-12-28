package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.world.entity.AbstractInterpolationHandler;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(AbstractInterpolationHandler.class)
abstract class ChartInterpolationMixin implements ChartParticipant {
    @Shadow @Final protected PositionAndRotation.Mutable lastPositionAndRotation;
    @Shadow protected abstract PositionAndRotation.Mutable interpolationData();

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        Vec3 delta = new Vec3(s.dx(), 0, s.dz());
        lastPositionAndRotation.addDelta(delta);
        var data = interpolationData();
        data.addDelta(delta);
        // Stepped interpolation translates its current and queued steps in addDelta.
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.world.entity.InterpolationHandler$InterpolationData")
abstract class ChartTargetMixin implements ChartParticipant {
    @Shadow public abstract void addDelta(Vec3 delta);

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        addDelta(new Vec3(s.dx(), 0, s.dz()));
    }
}

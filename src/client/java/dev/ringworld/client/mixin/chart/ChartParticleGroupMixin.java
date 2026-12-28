package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import java.util.Queue;
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ParticleGroup.class)
abstract class ChartParticleGroupMixin implements ChartParticipant {
    @Shadow @Final protected Queue<?> particles;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        for (Object p : particles) ChartParticipant.shift(p, s);
    }
}

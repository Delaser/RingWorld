package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import java.util.Map;
import java.util.Queue;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ParticleEngine.class)
abstract class ChartParticlesMixin implements ChartParticipant {
    @Shadow @Final private Queue<Particle> particlesToAdd;
    @Shadow @Final private Map<?, ?> particles;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        for (Particle p : particlesToAdd) ChartParticipant.shift(p, s);
        for (Object group : particles.values()) {
            for (Object p : (Queue<?>) group) ChartParticipant.shift(p, s);
        }
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.particle.Particle;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Particle.class)
abstract class ChartParticleMixin implements ChartParticipant {
    @Shadow protected double x;
    @Shadow protected double z;
    @Shadow protected double xo;
    @Shadow protected double zo;
    @Shadow private AABB bb;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        x += s.dx();
        z += s.dz();
        xo += s.dx();
        zo += s.dz();
        bb = bb.move(s.dx(), 0, s.dz());
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LivingEntity.class)
abstract class ChartLivingEntityMixin implements ChartParticipant {
    @Shadow protected double lerpX;
    @Shadow protected double lerpZ;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        lerpX += s.dx();
        lerpZ += s.dz();
    }
}

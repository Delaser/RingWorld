package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(AbstractMinecart.class)
abstract class ChartAbstractMinecartMixin implements ChartParticipant {
    @Shadow private double lerpX;
    @Shadow private double lerpZ;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        lerpX += s.dx();
        lerpZ += s.dz();
    }
}

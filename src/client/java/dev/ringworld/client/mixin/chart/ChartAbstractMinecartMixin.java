package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(AbstractMinecart.class)
abstract class ChartAbstractMinecartMixin implements ChartParticipant {
    @Shadow private double lx;
    @Shadow private double lz;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        lx += s.dx();
        lz += s.dz();
    }
}

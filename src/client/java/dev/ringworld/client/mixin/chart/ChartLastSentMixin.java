package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LocalPlayer.class)
abstract class ChartLastSentMixin implements ChartParticipant {
    @Shadow private double xLast;
    @Shadow private double zLast;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        xLast += s.dx();
        zLast += s.dz();
    }
}

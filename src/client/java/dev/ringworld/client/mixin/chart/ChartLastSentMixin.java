package dev.ringworld.client.mixin.chart;

import dev.ringworld.world.RingChartShift;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LocalPlayer.class)
abstract class ChartLastSentMixin implements dev.ringworld.client.chart.LastSent {
    @Shadow private double xLast;
    @Shadow private double zLast;

    @Override
    public void ringworld$lastSent(RingChartShift s) {
        xLast += s.dx();
        zLast += s.dz();
    }
}

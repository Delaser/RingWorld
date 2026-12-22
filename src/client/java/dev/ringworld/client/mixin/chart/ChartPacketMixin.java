package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.network.protocol.game.VecDeltaCodec;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(VecDeltaCodec.class)
abstract class ChartPacketMixin implements ChartParticipant {
    @Shadow private Vec3 base;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        base = base.add(s.dx(), 0, s.dz());
    }
}

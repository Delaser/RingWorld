package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Camera.class)
abstract class ChartCameraMixin implements ChartParticipant {
    @Shadow private Vec3 position;
    @Shadow @Final private BlockPos.MutableBlockPos blockPosition;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        position = position.add(s.dx(), 0, s.dz());
        blockPosition.move(s.dx(), 0, s.dz());
    }
}

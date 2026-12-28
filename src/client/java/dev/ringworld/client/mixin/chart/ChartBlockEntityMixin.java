package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BlockEntity.class)
abstract class ChartBlockEntityMixin implements ChartParticipant {
    @Shadow @Mutable @Final protected BlockPos worldPosition;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        worldPosition = worldPosition.offset(s.dx(), 0, s.dz());
    }
}

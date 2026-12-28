package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BlockAttachedEntity.class)
abstract class ChartAttachmentMixin implements ChartParticipant {
    @Shadow protected BlockPos pos;

    @Override
    public void ringworld$shiftChart(RingChartShift shift) {
        // History already moved the pose and box. A later variant change rebuilds them from this anchor.
        pos = shift.anchor(pos);
    }
}

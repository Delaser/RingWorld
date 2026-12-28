package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** A later direction or painting variant update rebuilds the box from this anchor. */
@Mixin(BlockAttachedEntity.class)
abstract class ChartAttachmentMixin implements ChartParticipant {
    @Shadow protected BlockPos pos;

    @Override
    public void ringworld$shiftChart(RingChartShift shift) {
        // ChartHistory already translated the exact centre and box. Recomputing the
        // anchor from the centre would move an even-width painting by a block.
        if (pos != null) pos = pos.offset(shift.dx(), 0, shift.dz());
    }
}

package dev.ringworld.client.chart;

import dev.ringworld.world.RingChartShift;
import net.minecraft.core.BlockPos;

/** Client-thread state that uses presentation positions. Never applied to the server level. */
public interface ChartParticipant {
    void ringworld$shiftChart(RingChartShift shift);

    /** The anchor can be a block away from the centre of an even-width hanging entity. */
    static BlockPos shiftAnchor(BlockPos pos, RingChartShift shift) {
        return pos == null ? null : pos.offset(shift.dx(), 0, shift.dz());
    }

    static void shift(Object owner, RingChartShift shift) {
        if (owner instanceof ChartParticipant participant) participant.ringworld$shiftChart(shift);
    }
}

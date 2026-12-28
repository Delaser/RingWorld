package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.RotatingSectionStorage;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(RotatingSectionStorage.class)
abstract class ChartGridCenterMixin implements ChartParticipant {
    @Shadow private SectionPos centerSectionPos;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        centerSectionPos = SectionPos.of(ChartKeys.section(centerSectionPos.asLong(), s));
    }
}

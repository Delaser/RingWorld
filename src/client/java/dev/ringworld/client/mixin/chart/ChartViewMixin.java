package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.SectionPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
abstract class ChartViewMixin implements ChartParticipant, dev.ringworld.client.chart.ChartGrid {
    @Shadow public SectionRenderDispatcher.RenderSection[] sections;
    @Shadow protected int sectionGridSizeX;
    @Shadow private SectionPos cameraSectionPos;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        for (var section : sections) ChartParticipant.shift(section, s);
        cameraSectionPos = SectionPos.of(ChartKeys.section(cameraSectionPos.asLong(), s));
    }

    @Override
    public int ringworld$grid() {
        return sectionGridSizeX;
    }
}

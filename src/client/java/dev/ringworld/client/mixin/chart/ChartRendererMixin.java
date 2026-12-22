package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LevelRenderer.class)
abstract class ChartRendererMixin implements ChartParticipant, dev.ringworld.client.chart.ChartGrid {
    @Shadow private ViewArea viewArea;
    @Shadow private SectionRenderDispatcher sectionRenderDispatcher;
    @Shadow @Final private SectionOcclusionGraph sectionOcclusionGraph;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartParticipant.shift(viewArea, s);
        ChartParticipant.shift(sectionOcclusionGraph, s);
    }


    @Override
    public int ringworld$grid() {
        if (sectionRenderDispatcher != null && !((dev.ringworld.client.chart.ChartWorkers) sectionRenderDispatcher).ringworld$idle()) return 0;
        if (((dev.ringworld.client.chart.ChartGrid) sectionOcclusionGraph).ringworld$grid() == 0) return 0;
        return viewArea == null ? 0 : ((dev.ringworld.client.chart.ChartGrid) viewArea).ringworld$grid();
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LevelRenderer.class)
abstract class ChartRendererMixin implements ChartParticipant, dev.ringworld.client.chart.ChartGrid {
    @Shadow private ViewArea viewArea;
    @Shadow private ChunkRenderDispatcher chunkRenderDispatcher;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartParticipant.shift(viewArea, s);
    }


    @Override
    public int ringworld$grid() {
        if (chunkRenderDispatcher != null && !((dev.ringworld.client.chart.ChartWorkers) chunkRenderDispatcher).ringworld$idle()) return 0;
        return viewArea == null ? 0 : ((dev.ringworld.client.chart.ChartGrid) viewArea).ringworld$grid();
    }
}

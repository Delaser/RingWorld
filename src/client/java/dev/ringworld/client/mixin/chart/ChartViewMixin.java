package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
abstract class ChartViewMixin implements ChartParticipant, dev.ringworld.client.chart.ChartGrid {
    @Shadow public ChunkRenderDispatcher.RenderChunk[] chunks;
    @Shadow protected int chunkGridSizeX;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        for (var section : chunks) ChartParticipant.shift(section, s);
    }

    @Override
    public int ringworld$grid() {
        return chunkGridSizeX;
    }
}

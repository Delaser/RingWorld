package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.concurrent.Future;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SectionOcclusionGraph.class)
abstract class ChartGraphMixin implements ChartParticipant, dev.ringworld.client.chart.ChartGrid {
    @Shadow private Future<?> fullUpdateTask;
    @Shadow public abstract void invalidate();
    @Shadow @Final private LongOpenHashSet emptySections;
    @Shadow @Final private LongOpenHashSet loadedChunks;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartKeys.sections(emptySections, s);
        ChartKeys.chunks(loadedChunks, s);
        invalidate();
    }

    public int ringworld$grid() {
        return fullUpdateTask == null || fullUpdateTask.isDone() ? 1 : 0;
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.RotatingSectionStorage;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
abstract class ChartViewMixin implements ChartParticipant, dev.ringworld.client.chart.ChartGrid {
    @Shadow @Final private RotatingSectionStorage<SectionRenderDispatcher.RenderSection> sections;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartParticipant.shift(sections, s);
        sections.forEach(section -> ChartParticipant.shift(section, s));
    }

    @Override
    public int ringworld$grid() {
        return 2 * sections.radius() + 1;
    }
}

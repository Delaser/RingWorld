package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.SectionUpdateTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LevelExtractor.class)
abstract class ChartExtractorMixin implements ChartParticipant {
    @Shadow private SectionUpdateTracker sectionUpdateTracker;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartParticipant.shift(sectionUpdateTracker, s);
    }
}

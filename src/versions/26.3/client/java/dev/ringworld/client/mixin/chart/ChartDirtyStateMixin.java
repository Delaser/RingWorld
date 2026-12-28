package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.SectionUpdateTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SectionUpdateTracker.SectionDirtyState.class)
abstract class ChartDirtyStateMixin implements ChartParticipant {
    @Shadow private long sectionNode;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        // setSectionNode would mark every cached section for recompilation.
        sectionNode = ChartKeys.section(sectionNode, s);
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.client.RotatingSectionStorage;
import net.minecraft.client.SectionUpdateTracker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SectionUpdateTracker.class)
abstract class ChartTrackerMixin implements ChartParticipant {
    @Shadow @Final private RotatingSectionStorage<?> storage;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartParticipant.shift(storage, s);
        storage.forEach(state -> ChartParticipant.shift(state, s));
    }
}

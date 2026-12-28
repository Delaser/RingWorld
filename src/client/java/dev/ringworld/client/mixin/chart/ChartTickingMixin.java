package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(TransientEntitySectionManager.class)
abstract class ChartTickingMixin implements ChartParticipant {
    @Shadow @Final private LongSet tickingChunks;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ChartKeys.chunks(tickingChunks, s);
    }
}

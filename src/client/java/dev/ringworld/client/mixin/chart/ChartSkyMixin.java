package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap")
abstract class ChartSkyMixin implements dev.ringworld.client.chart.SkyColumns {
    @Shadow @Final private Long2IntOpenHashMap topSections;

    @Override
    public void ringworld$shiftSky(RingChartShift s) {
        var old = topSections.clone();
        topSections.clear();
        old.long2IntEntrySet().forEach(e ->
                topSections.put(ChartKeys.section(e.getLongKey(), s), e.getIntValue()));
    }
}

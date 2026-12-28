package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(DataLayerStorageMap.class)
abstract class ChartLightMapMixin implements ChartParticipant {
    @Shadow @Final protected Long2ObjectOpenHashMap<DataLayer> map;
    @Shadow public abstract void clearCache();

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        var old = map.clone();
        map.clear();
        old.long2ObjectEntrySet().forEach(e -> map.put(ChartKeys.section(e.getLongKey(), s), e.getValue()));
        clearCache();
        if ((Object) this instanceof dev.ringworld.client.chart.SkyColumns sky) sky.ringworld$shiftSky(s);
    }
}

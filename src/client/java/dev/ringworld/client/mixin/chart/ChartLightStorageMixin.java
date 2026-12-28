package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartKeys;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LayerLightSectionStorage.class)
abstract class ChartLightStorageMixin implements ChartParticipant {
    @Shadow @Final protected Long2ByteMap sectionStates;
    @Shadow @Final private LongSet columnsWithSources;
    @Shadow protected volatile DataLayerStorageMap<?> visibleSectionData;
    @Shadow @Final protected DataLayerStorageMap<?> updatingSectionData;
    @Shadow @Final protected LongSet changedSections;
    @Shadow @Final protected LongSet sectionsAffectedByLightUpdates;
    @Shadow @Final protected Long2ObjectMap<DataLayer> queuedSections;
    @Shadow @Final private LongSet columnsToRetainQueuedDataFor;
    @Shadow @Final private LongSet toRemove;

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        // All queued propagation was drained in the old chart. Publish a new
        // read snapshot so workers already reading the old map can finish.
        var states = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap(sectionStates);
        sectionStates.clear();
        states.long2ByteEntrySet().forEach(e ->
                sectionStates.put(ChartKeys.section(e.getLongKey(), s), e.getByteValue()));
        ChartKeys.sections(columnsWithSources, s);
        ChartKeys.sections(changedSections, s);
        ChartKeys.sections(sectionsAffectedByLightUpdates, s);
        ChartKeys.sections(columnsToRetainQueuedDataFor, s);
        ChartKeys.sections(toRemove, s);
        synchronized (queuedSections) {
            var pending = new Long2ObjectOpenHashMap<>(queuedSections);
            queuedSections.clear();
            pending.long2ObjectEntrySet().forEach(e ->
                    queuedSections.put(ChartKeys.section(e.getLongKey(), s), e.getValue()));
        }
        ChartParticipant.shift(updatingSectionData, s);
        visibleSectionData = updatingSectionData.copy();
        visibleSectionData.disableCache();
    }
}

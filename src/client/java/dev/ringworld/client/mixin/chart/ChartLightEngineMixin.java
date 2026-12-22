package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LightEngine.class)
abstract class ChartLightEngineMixin implements ChartParticipant {
    @Shadow @Final protected LayerLightSectionStorage<?> storage;
    @Shadow protected abstract void clearChunkCache();

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        clearChunkCache();
        ChartParticipant.shift(storage, s);
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartPrediction;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BlockStatePredictionHandler.class)
abstract class ChartPredictionMixin implements ChartPrediction {
    @Shadow @Final private Long2ObjectOpenHashMap<?> serverVerifiedStates;

    @Override
    public boolean ringworld$pendingEdits() {
        return !serverVerifiedStates.isEmpty();
    }
}

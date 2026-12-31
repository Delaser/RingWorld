package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartClouds;
import dev.ringworld.client.chart.ChartLighting;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.client.chart.ChartPrediction;
import dev.ringworld.client.compat.SodiumChartTracker;
import dev.ringworld.world.RingChartShift;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.prediction.BlockStatePredictionHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
abstract class ChartLevelMixin implements ChartParticipant, ChartLighting, ChartPrediction, ChartClouds {
    // A secondary cache can finish loading a real chunk without running the
    // vanilla ClientChunkCache.replaceWithPacketData invocation Sodium observes.
    @Inject(method = "onChunkLoaded", at = @At("TAIL"))
    private void ringworld$cameraBlockData(ChunkPos pos, CallbackInfo ci) {
        SodiumChartTracker.secondaryLoaded((ClientLevel) (Object) this, pos);
    }

    // Per-level lifetime. Preserve unwrapped travel for custom cloud textures
    // whose repeat distance need not divide the circumference.
    @Unique private long ringworld$cloudOriginX;

    @Override public long ringworld$cloudOriginX() { return ringworld$cloudOriginX; }

    @Shadow @Final private BlockStatePredictionHandler blockStatePredictionHandler;

    @Override
    public boolean ringworld$pendingEdits() {
        return blockStatePredictionHandler.isPredicting()
                || ((ChartPrediction) blockStatePredictionHandler).ringworld$pendingEdits();
    }

    @Shadow @Final private Deque<Runnable> lightUpdateQueue;
    @Shadow @Final private TransientEntitySectionManager<Entity> entityStorage;

    @Override
    public boolean ringworld$prepareLighting() {
        // Old closures contain chart coordinates. Bound this extra work even if
        // another light engine queues new work during propagation.
        int count = Math.min(32, lightUpdateQueue.size());
        for (int i = 0; i < count && !lightUpdateQueue.isEmpty(); i++) lightUpdateQueue.removeFirst().run();
        if (!lightUpdateQueue.isEmpty()) return false;
        var light = ((ClientLevel) (Object) this).getChunkSource().getLightEngine();
        if (light.hasLightWork()) light.runLightUpdates();
        return lightUpdateQueue.isEmpty() && !light.hasLightWork();
    }

    @Override
    public void ringworld$shiftChart(RingChartShift s) {
        ClientLevel level = (ClientLevel) (Object) this;
        var light = level.getChunkSource().getLightEngine();
        for (var layer : net.minecraft.world.level.LightLayer.values()) {
            ChartParticipant.shift(light.getLayerListener(layer), s);
        }
        ChartParticipant.shift(entityStorage, s);
        ringworld$cloudOriginX += s.dx();
        level.clearTintCaches();
    }
}

package dev.ringworld.client.mixin.chart;

import dev.ringworld.client.chart.ChartClouds;
import dev.ringworld.client.chart.ChartLighting;
import dev.ringworld.client.chart.ChartParticipant;
import dev.ringworld.world.RingChartShift;
import java.util.Deque;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.TransientEntitySectionManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ClientLevel.class)
abstract class ChartLevelMixin implements ChartParticipant, ChartLighting, ChartClouds {
    // Relative to the loaded level, never the player or the save. Do not
    // assume a repeat period for a resource pack's cloud texture.
    @Unique private long ringworld$cloudOriginX;
    @Override public long ringworld$cloudOriginX() { return ringworld$cloudOriginX; }

    @Shadow @Final private Deque<Runnable> lightUpdateQueue;
    @Shadow @Final private TransientEntitySectionManager<Entity> entityStorage;
    @Shadow @Final private LevelExtractor levelExtractor;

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
        ringworld$cloudOriginX += s.dx();
        ClientLevel level = (ClientLevel) (Object) this;
        var light = level.getChunkSource().getLightEngine();
        for (var layer : net.minecraft.world.level.LightLayer.values()) {
            ChartParticipant.shift(light.getLayerListener(layer), s);
        }
        ChartParticipant.shift(entityStorage, s);
        level.clearTintCaches();
        ChartParticipant.shift(levelExtractor, s);
    }
}

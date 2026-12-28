package dev.ringworld.client.chart;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.chunk.RingClientChunkMaps;
import dev.ringworld.client.mixin.chart.ChartLevelPredictionAccess;
import dev.ringworld.client.mixin.chart.ChartPredictionAccess;
import dev.ringworld.world.RingChartShift;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import java.util.ArrayList;

/** A single client-thread change of coordinates, before simulation or frame extraction. */
public final class ClientChartRebase {
    private ClientChartRebase() {}

    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null || client.player.level() != client.level) return;
        RingGeometry ring = ClientRingState.terrainGeometry();
        if (ring == null) return;
        double x = client.player.getX(), z = client.player.getZ();
        if (Math.abs(x) < RingChartShift.MIN_INTERVAL && (!ring.toroidal() || Math.abs(z) < RingChartShift.MIN_INTERVAL)) return;
        int grid = ((ChartGrid) client.levelRenderer).ringworld$grid();
        RingChartShift shift = RingChartShift.plan(ring, x, z, grid);
        if (shift != RingChartShift.NONE) apply(client, shift);
    }

    static void apply(Minecraft client, RingChartShift shift) {
        var level = client.level;
        // Vanilla holds both a BlockPos key and a player rollback position in the old
        // image until the server confirms the edit. Retry the whole shift next tick.
        var prediction = ((ChartLevelPredictionAccess) level).ringworld$blockStatePredictionHandler();
        if (!shift.canApply(prediction.isPredicting(),
                !((ChartPredictionAccess) prediction).ringworld$serverVerifiedStates().isEmpty(),
                client.gameMode != null && client.gameMode.isDestroying())) return;
        var storage = RingClientChunkMaps.get(level.getChunkSource());
        if (storage == null) return;
        // Moving an entity updates its section membership. Snapshot before moving
        // anything and visit each passenger exactly once, including a local rider.
        var entities = new ArrayList<Entity>();
        level.entitiesForRendering().forEach(entities::add);
        if (!entities.contains(client.player)) return;
        Entity camera = client.getCameraEntity();
        if (camera != null && camera.level() == level && !entities.contains(camera)) entities.add(camera);
        var terrainTracker = dev.ringworld.client.compat.SodiumChartTracker.forShift(level);
        if (terrainTracker == null || !((ChartLighting) level).ringworld$prepareLighting()) return;
        ChartParticipant.shift(level, shift);
        ChartParticipant.shift(storage, shift);
        for (Entity entity : entities) ((ChartHistory) entity).ringworld$shiftHistory(shift);
        ChartParticipant.shift(client.particleEngine, shift);
        ChartParticipant.shift(dev.ringworld.client.RingMinecraftClientAccess.camera(client), shift);
        ChartParticipant.shift(client.levelRenderer, shift);
        terrainTracker.ringworld$shiftChart(shift);
        ClientRingState.shiftPresentationOrigin(shift.dx());
    }
}

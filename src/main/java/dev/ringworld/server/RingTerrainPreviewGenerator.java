package dev.ringworld.server;

import dev.ringworld.RingWorldMod;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingTerrainPreview;
import dev.ringworld.world.RingTerrainPreviewStage;
import dev.ringworld.world.RingTerrainPreviewSampler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/** Capture the generator inputs and fixed vertical range on the server
 * thread. The preview worker must never traverse the live level or Atlas. */
record RingTerrainPreviewGenerator(long worldHash, RingGeometry geometry, ChunkGenerator generator,
                                   RandomState randomState, LevelHeightAccessor height) {
    static RingTerrainPreviewGenerator capture(ServerLevel world, long worldHash, RingGeometry geometry) {
        var source = world.getChunkSource();
        return new RingTerrainPreviewGenerator(worldHash, geometry, source.getGenerator(), source.randomState(),
                LevelHeightAccessor.create(world.getMinY(), world.getHeight()));
    }

    RingTerrainPreview generate(RingTerrainPreviewStage stage) {
        long started = System.nanoTime();
        RingTerrainPreview preview = RingTerrainPreviewSampler.generate(
                worldHash, geometry, stage, generator, randomState, height);
        if (preview == null) return null;
        RingWorldMod.LOGGER.info(
                "Generated {} RingWorld terrain preview: {}x{} colour / {}x{} terrain in {} ms",
                stage.logLabel(), preview.columns(), preview.rows(),
                Math.min(preview.columns(), stage.terrainColumns()),
                Math.min(preview.rows(), stage.terrainRows()),
                Math.round((System.nanoTime() - started) / 1_000_000.0));
        return preview;
    }
}

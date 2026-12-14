package dev.ringworld.world;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/** Bind this game's periodic biome resolver for both seed preview screens. */
public final class RingTerrainPreviewSampler {
    private RingTerrainPreviewSampler() { }

    public static RingTerrainPreview generate(
            long worldHash, RingGeometry geometry, RingTerrainPreviewStage stage,
            ChunkGenerator generator, RandomState randomState,
            LevelHeightAccessor heightAccessor) {
        if (!(generator instanceof RingWorldGeneratorAccess access)) return null;
        var biomeSource = generator.getBiomeSource();
        var sampler = access.ringworld$getPeriodicClimateSampler(randomState);
        var resolver = biomeSource.createResolver(sampler);
        return RingPreviewColumns.during(geometry, stage, () -> RingTerrainPreviewGrid.generate(
                worldHash, geometry, stage, generator, randomState, heightAccessor, resolver::getNoiseBiome));
    }
}

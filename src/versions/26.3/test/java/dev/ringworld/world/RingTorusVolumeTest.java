package dev.ringworld.world;

import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RingTorusVolumeTest {
    @Test void netherNoiseVolumesAgreeWithScalarSamplingThroughBothWraps() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var ring = new RingGeometry(128, 2048).netherTorus();
        var leaf = new RingCompiledNoiseTest.CoordinateLeaf(true);
        var router = new NoiseRouter(leaf, leaf, leaf, leaf, leaf, leaf, leaf, leaf);
        var rewrite = new RingNoiseRouter(ring, RingTerrainNoiseMapping.CURRENT,
                RingWorldGenerationSettings.DEFAULT, 123, 63, router);
        var sampler = rewrite.rewrite(leaf).compileSampler(null);
        var volume = new DensityVolume(11, 9, 13, -105, 4, -111, 13, 9, 11);
        var data = DensityBuffer.createUnpooled(volume.size());
        var context = SamplerContext.EMPTY_UNCACHED;
        sampler.sampleVolume(context, data, volume);
        for (int x = 0; x < volume.sizeX(); x++) for (int z = 0; z < volume.sizeZ(); z++) {
            for (int y = 0; y < volume.sizeY(); y++) {
                int bx = volume.blockX(x), by = volume.blockY(y), bz = volume.blockZ(z);
                float scalar = sampler.sampleValue(context, bx, by, bz);
                assertEquals(scalar, data.get(volume.indexUnchecked(x, y, z)));
                assertEquals(scalar, sampler.sampleValue(context, bx + ring.circumferenceBlocks(),
                        by, bz - ring.widthBlocks()));
            }
        }
    }

}

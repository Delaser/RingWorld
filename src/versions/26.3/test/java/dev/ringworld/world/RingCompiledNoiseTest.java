package dev.ringworld.world;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.densityfunction.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RingCompiledNoiseTest {
    @org.junit.jupiter.api.BeforeAll
    static void bootstrapVanillaCodecs() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void compiledLeafKeepsScalarAndStridedVolumePeriodicAndTransformsOnce() {
        RingGeometry geometry = new RingGeometry(128, 2048);
        DensityFunction leaf = new CoordinateLeaf();
        NoiseRouter router = new NoiseRouter(leaf, leaf, leaf, leaf, leaf, leaf, leaf, leaf);
        RingNoiseRouter rewrite = new RingNoiseRouter(geometry, RingTerrainNoiseMapping.CURRENT,
                RingWorldGenerationSettings.DEFAULT, 123, 63, router);
        DensityFunction wrapped = rewrite.rewrite(leaf);
        assertSame(wrapped, rewrite.rewrite(leaf));
        assertEquals(DensityFunction.ALL_AXES, wrapped.domainAxes());
        DensitySampler sampler = wrapped.compileSampler(null);
        DensityVolume volume = new DensityVolume(9, 5, 7, -4, -16, -48, 3, 4, 8);
        DensityBuffer values = DensityBuffer.createUnpooled(volume.size());
        sampler.sampleVolume(SamplerContext.EMPTY_UNCACHED, values, volume);
        RingNoiseCoordinates coordinates = RingNoiseCoordinates.forGeometry(geometry);
        for (int z = 0; z < volume.sizeZ(); z++) for (int x = 0; x < volume.sizeX(); x++)
            for (int y = 0; y < volume.sizeY(); y++) {
                int bx = volume.blockX(x), by = volume.blockY(y), bz = volume.blockZ(z);
                float expected = coordinates.noiseX(bx, bz) * 3f + by;
                assertEquals(expected, values.get(volume.indexUnchecked(x, y, z)));
                assertEquals(expected, sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, bx, by, bz));
                assertEquals(expected, sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, bx + 2048, by, bz));
                assertEquals(expected, sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, bx - 4096, by, bz));
            }
    }

    @Test
    void archipelagoAndRiverMatchScalarResultsAcrossEveryStridedColumn() {
        var geometry = new RingGeometry(256, 16384);
        var settings = RingWorldGenerationSettings.DEFAULT.withLayout(RingWorldLayout.ARCHIPELAGO)
                .withContinuousRiver(true);
        var router = new NoiseRouter(new CoordinateLeaf(true), new CoordinateLeaf(true),
                new CoordinateLeaf(true), new CoordinateLeaf(true), new CoordinateLeaf(true),
                new CoordinateLeaf(true), new CoordinateLeaf(true), new CoordinateLeaf(true));
        var rewrite = new RingNoiseRouter(geometry, RingTerrainNoiseMapping.CURRENT, settings, 123, 63, router);
        var field = new RingMacroTerrain(geometry, 123, settings);
        var coords = RingNoiseCoordinates.forGeometry(geometry);
        for (var input : new DensityFunction[]{router.continents(), router.chunkSurfaceLevel(), router.finalDensity()}) {
            var sampler = rewrite.rewrite(input).compileSampler(null);
            var volume = new DensityVolume(11, 19, 17, -63, -32, -56, 13, 9, 7);
            var data = DensityBuffer.createUnpooled(volume.size());
            sampler.sampleVolume(SamplerContext.EMPTY_UNCACHED, data, volume);
            for (int x = 0; x < volume.sizeX(); x++) for (int z = 0; z < volume.sizeZ(); z++) {
                int bx = volume.blockX(x), bz = volume.blockZ(z);
                double land = field.landBias(bx, bz), river = field.riverInfluence(bx, bz);
                for (int y = 0; y < volume.sizeY(); y++) {
                    int by = volume.blockY(y);
                    double base = CoordinateLeaf.value(coords.noiseX(bx, bz), by, coords.noiseZ(bx, bz));
                    double expected;
                    if (input == router.continents()) expected = Math.clamp(base + 0.62 * land, -1.0, 1.0);
                    else if (input == router.chunkSurfaceLevel()) expected = Math.min(base + 13.0 * land,
                            river > 0.0 ? 62.0 + (1.0 - river) * 4.0 : Double.POSITIVE_INFINITY);
                    else {
                        expected = base + land * 0.36 * Math.max(0.0, 1.0 - Math.abs(by - 63) / 64.0);
                        if (river > 0.0 && by >= 56.0 + (1.0 - river) * 9.0)
                            expected = Math.min(expected, -0.35 - river * 0.65);
                    }
                    assertEquals((float)expected, data.get(volume.indexUnchecked(x, y, z)));
                    assertEquals((float)expected, sampler.sampleValue(SamplerContext.EMPTY_UNCACHED, bx, by, bz));
                }
            }
        }
    }

    record CoordinateLeaf(boolean useZ) implements DensityFunction, RingCoordinateDensityFunction {
        CoordinateLeaf() { this(false); }
        static float value(int x, int y, int z) { return x * 0.0002f + y * 0.001f + z * 0.0005f; }
        @Override public DensitySampler compileSampler(CompileContext compiler) {
            return new DensitySampler() {
                @Override public float sampleValue(SamplerContext context, int x, int y, int z) {
                    return useZ ? value(x, y, z) : x * 3f + y;
                }
                @Override public void sampleVolume(SamplerContext context, DensityBuffer values, DensityVolume volume) {
                    throw new AssertionError("The cylindrical wrapper samples transformed coordinates");
                }
            };
        }
        @Override public DensityFunction rewriteChildren(DfRewriteRule rule) { return this; }
        @Override public Interval range() { return Interval.INFINITE; }
        @Override public int domainAxes() { return useZ ? ALL_AXES : AXIS_X | AXIS_Y; }
        @Override public MapCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException(); }
    }
}

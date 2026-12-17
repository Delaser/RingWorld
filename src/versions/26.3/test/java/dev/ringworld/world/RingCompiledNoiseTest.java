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
        var settings = new RingWorldGenerationSettings(
                RingAtlasFidelity.BALANCED, RingWorldLayout.ARCHIPELAGO, true, false, 1);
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

    private static RingCompiledSamplers samplers(DensityFunction leaf) {
        NoiseRouter router = new NoiseRouter(leaf, leaf, leaf, leaf, leaf, leaf, leaf, leaf);
        return new RingCompiledSamplers(new RingNoiseRouter(new RingGeometry(128, 2048),
                RingTerrainNoiseMapping.CURRENT, RingWorldGenerationSettings.DEFAULT, 12L, 63, router));
    }

    @Test
    void compiledResultsRequireTheSameCompilerFunctionAndMapping() {
        var leaf = new CoordinateLeaf();
        var cache = samplers(leaf);
        var compiler = new DensityFunctionCompiler(null);
        var otherCompiler = new DensityFunctionCompiler(null);
        var mapped = cache.mapper().rewrite(leaf);
        var compiled = mapped.compileSampler(null);
        assertNull(cache.find(compiler, mapped));
        cache.remember(compiler, mapped, null);
        assertNull(cache.find(compiler, mapped));
        cache.remember(compiler, mapped, compiled);
        assertSame(compiled, cache.find(compiler, cache.mapper().rewrite(leaf)));
        assertNull(cache.find(otherCompiler, mapped));
        assertNull(cache.find(compiler, leaf));
        assertNull(samplers(leaf).find(compiler, mapped));
        var equalLeaf = new CoordinateLeaf();
        assertEquals(leaf, equalLeaf);
        cache.remember(compiler, leaf, compiled);
        assertNull(cache.find(compiler, equalLeaf));
    }

    @Test
    void concurrentPublicationIsBoundedAndNeverDropsAnEarlierSampler() throws Exception {
        var leaf = new CoordinateLeaf();
        var cache = samplers(leaf);
        var compiler = new DensityFunctionCompiler(null);
        var compiled = leaf.compileSampler(null);
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var tasks = new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for (int i = 0; i < 80; i++) tasks.add(workers.submit(() -> {
                cache.remember(compiler, leaf, compiled);
                assertSame(compiled, cache.find(compiler, leaf));
            }));
            for (var task : tasks) task.get();
        }
        for (int i = 1; i < 32; i++) {
            var another = new CoordinateLeaf();
            cache.remember(compiler, another, compiled);
            assertSame(compiled, cache.find(compiler, another));
        }
        var over = new CoordinateLeaf(true);
        cache.remember(compiler, over, compiled);
        assertNull(cache.find(compiler, over));
        assertSame(compiled, cache.find(compiler, leaf));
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

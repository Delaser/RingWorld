package dev.ringworld.world;

import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseRouter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The 26.1 and 26.2 provider may interleave columns in any order.
 * 26.3+ supplies its own compiled-volume version of this test. */
class RingCompiledNoiseTest {
    @BeforeAll
    static void bootstrapVanillaCodecs() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void arbitraryProviderOrderMatchesPointSamplingIncludingBothSidesOfWrap() {
        var g = new RingGeometry(256, 16384);
        var settings = RingWorldGenerationSettings.DEFAULT.withLayout(RingWorldLayout.ARCHIPELAGO)
                .withContinuousRiver(true);
        var constant = DensityFunctions.constant(0.125);
        var router = new NoiseRouter(constant, constant, constant, constant, constant, constant,
                constant, constant, constant, constant, constant, constant, constant, constant, constant);
        var wrapped = RingNoiseRouter.wrap(router, g, RingTerrainNoiseMapping.CURRENT, settings, 123, 63);
        var points = new DensityFunction.ContextProvider() {
            @Override
            public DensityFunction.FunctionContext forIndex(int index) {
                int column = index / 7;
                int x = (column % 3 == 0 ? 16384 : 0) + (column % 13 - 6) * 21;
                int z = (column / 2 % 23 - 11) * 8;
                return new DensityFunction.SinglePointContext(x, (index % 7) * 32 - 24, z);
            }

            @Override
            public void fillAllDirectly(double[] values, DensityFunction density) {
                for (int i = 0; i < values.length; i++) values[i] = density.compute(forIndex(i));
            }
        };
        for (var density : new DensityFunction[]{wrapped.continents(), wrapped.preliminarySurfaceLevel(),
                wrapped.finalDensity()}) {
            double[] values = new double[4093];
            density.fillArray(values, points);
            for (int i = 0; i < values.length; i++) {
                assertEquals(density.compute(points.forIndex(i)), values[i]);
            }
        }
    }
}

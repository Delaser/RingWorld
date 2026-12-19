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

    private static final class CoordinateLeaf implements DensityFunction, RingCoordinateDensityFunction {
        @Override public double compute(FunctionContext pos) {
            return pos.blockX() + 2.0 * pos.blockZ() + 0.125 * pos.blockY();
        }
        @Override public void fillArray(double[] values, ContextProvider provider) {
            provider.fillAllDirectly(values, this);
        }
        @Override public DensityFunction mapAll(Visitor visitor) { return visitor.apply(this); }
        public DensityFunction mapChildren(Visitor visitor) { return this; }
        @Override public double minValue() { return -1.0E9; }
        @Override public double maxValue() { return 1.0E9; }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException();
        }
    }

    @Test
    void netherScalarAndBulkNoiseMatchAtBothSeamsAndCorner() {
        var g = new RingGeometry(128, 2048).netherTorus();
        var f = new CoordinateLeaf();
        var router = new NoiseRouter(f, f, f, f, f, f, f, f, f, f, f, f, f, f, f);
        var density = RingNoiseRouter.wrap(router, g).finalDensity();
        var points = new DensityFunction.ContextProvider() {
            @Override
            public DensityFunction.FunctionContext forIndex(int i) {
                return new DensityFunction.SinglePointContext(i % 128 - 110, i % 53, i / 128 - 110);
            }
            @Override
            public void fillAllDirectly(double[] values, DensityFunction density) {
                for (int i = 0; i < values.length; i++) values[i] = density.compute(forIndex(i));
            }
        };
        double[] values = new double[128 * 128];
        density.fillArray(values, points);
        for (int i = 0; i < values.length; i++) {
            var p = points.forIndex(i);
            assertEquals(density.compute(p), values[i]);
            assertEquals(values[i], density.compute(new DensityFunction.SinglePointContext(
                    p.blockX() + g.circumferenceBlocks(), p.blockY(), p.blockZ() - g.widthBlocks())));
        }
        // Outside the seam blend the original vanilla sample must be unchanged.
        var interior = new DensityFunction.SinglePointContext(500, 48, 320);
        assertEquals(f.compute(interior), density.compute(interior));
    }
}

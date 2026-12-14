package dev.ringworld.world;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.Interval;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.Noise;
import net.minecraft.world.level.levelgen.synth.NoiseStack;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class RingTerrainColumnsTest {
    private static final SamplerContext CONTEXT = SamplerContext.EMPTY_UNCACHED;

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static NoiseFunction.Sampler noise(long seed) {
        return new NoiseFunction.Sampler(
                NormalNoise.createParity(-7, 1, 1, 1, 0, 1).create(RandomSource.create(seed)), 0.75, 1.5);
    }

    @Test void onlyWorksOnAlignedTerrainVolumesAndRecognizedLeaves() {
        assertTrue(RingTerrainColumns.supports(volume(-16, -64, 32)));
        assertFalse(RingTerrainColumns.supports(volume(-4, -64, 32)));
        assertFalse(RingTerrainColumns.supports(volume(-16, -64, 4)));
        assertFalse(RingTerrainColumns.supports(new DensityVolume(5, 48, 5, 0, 0, 0, 4, 8, 4)));
        assertFalse(RingTerrainColumns.supports(new DensityVolume(5, 49, 5, 0, 0, 0, 4, 4, 4)));
        assertFalse(RingTerrainColumns.supports(new DensityVolume(2, 49, 2, 0, 0, 0, 4, 8, 4)));

        Noise other = new Noise() {
            @Override public Interval range() { return Interval.INFINITE; }
            @Override public float get(double x, double z) { throw new AssertionError(); }
            @Override public float get(double x, double y, double z) { throw new AssertionError(); }
        };
        assertNull(RingTerrainColumns.create(new NoiseFunction.Sampler(other, 1, 1), false));
        var generic = NoiseStack.builder().add(other, 1, 1).build();
        assertNull(RingTerrainColumns.create(new NoiseFunction.Sampler(generic, 1, 1), false));
        assertNotNull(RingTerrainColumns.create(noise(13), false));
    }

    @Test void bothEdgesUseExactMappedKeysIncludingTheVerticalOrigin() {
        var random = RandomSource.create(77L);
        var blend = new BlendedNoise(0.25, 0.125, 80, 160, 8).compileSampler(random);
        assertNull(RingTerrainColumns.create(blend, false));
        var table = RingTerrainColumns.create(blend, true);
        assertNotNull(table);
        int edge = RingTerrainColumns.slot(-16, -4);
        assertEquals(edge, RingTerrainColumns.slot(16, 508));
        for (int i = 0; i < 2; i++) {
            check(table, blend, edge, -1988, 4567, -64);
            check(table, blend, edge, -1988, 4567, -64);
            check(table, blend, edge, -1988, 4567, -56);
            check(table, blend, edge, -1987, 4567, -56);
            check(table, blend, edge, -1987, 4568, -56);
        }
        int borders = 0;
        for (int x = -16; x <= 0; x += 4) for (int z = -32; z <= -16; z += 4) {
            if (RingTerrainColumns.slot(x, z) >= 0) borders++;
        }
        assertEquals(16, borders);
    }

    @Test void concurrentReplacementAndDifferentSeedsMatchIndependentScalarResults() throws Exception {
        var a = noise(10);
        var b = noise(11);
        var aa = RingTerrainColumns.create(a, false);
        var bb = RingTerrainColumns.create(b, false);
        var futures = new ArrayList<Future<?>>();
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (int i = 0; i < 8; ++i) {
                int worker = i;
                futures.add(pool.submit(() -> {
                    for (int n = 0; n < 128; n++) {
                        int slot = RingTerrainColumns.slot(4, -16);
                        int x = (n & 3) * 1024 + worker;
                        check(aa, a, slot, x, -322, -64);
                        check(bb, b, slot, x, -322, -64);
                    }
                }));
            }
            for (var future : futures) future.get();
        }
    }

    private static DensityVolume volume(int x, int minY, int z) {
        return new DensityVolume(5, 49, 5, x, minY, z, 4, 8, 4);
    }

    private static void check(RingTerrainColumns table, DensitySampler sampler, int slot, int x, int z, int y0) {
        var v = volume(0, y0, 0);
        var buf = DensityBuffer.createUnpooled(51);
        assertEquals(50, table.write(CONTEXT, buf, 1, v, x, z, slot));
        for (int y = 0; y < 49; ++y) {
            assertEquals(Float.floatToRawIntBits(sampler.sampleValue(CONTEXT, x, v.blockY(y), z)),
                    Float.floatToRawIntBits(buf.get(y + 1)));
        }
        buf.set(1, Float.NaN);
    }
}

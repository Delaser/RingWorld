package dev.ringworld.world;

import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.synth.Noise;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.*;

class RingPreviewColumnsTest {
    private static final RingGeometry SHORT = new RingGeometry(128, 2048);
    private static final DensityVolume VOLUME = new DensityVolume(2, 5, 2, 0, -16, 0, 4, 8, 4);

    @Test void scopeIsDensePreviewOnlyAndReleasesOnCancellation() {
        var sampler = new Probe(1).sampler();
        assertNull(RingPreviewColumns.forVolume(sampler, false, VOLUME));
        for (var stage : RingTerrainPreviewStage.values()) {
            var result = RingPreviewColumns.during(SHORT, stage,
                    () -> RingPreviewColumns.forVolume(sampler, false, VOLUME));
            assertEquals(stage.terrainColumns() > 256, result != null);
        }
        assertNull(RingPreviewColumns.during(new RingGeometry(256, 16384), RingTerrainPreviewStage.ULTRA,
                () -> RingPreviewColumns.forVolume(sampler, false, VOLUME)));
        assertThrows(CancellationException.class, () -> RingPreviewColumns.during(SHORT, RingTerrainPreviewStage.ULTRA,
                () -> {
                    assertNotNull(RingPreviewColumns.forVolume(sampler, false, VOLUME));
                    throw new CancellationException();
                }));
        assertNull(RingPreviewColumns.forVolume(sampler, false, VOLUME));
    }

    @Test void samplerCoordinatesAndCompleteVerticalRangeOwnEachRun() {
        var noise = new Probe(1);
        var sampler = noise.sampler();
        RingPreviewColumns.during(SHORT, RingTerrainPreviewStage.ULTRA, () -> {
            var columns = RingPreviewColumns.forVolume(sampler, false, VOLUME);
            check(columns, VOLUME, -4, 19, 1);
            check(columns, VOLUME, -4, 19, 1);
            assertEquals(5, noise.calls);
            check(columns, VOLUME, -3, 19, 1);
            check(columns, VOLUME, -4, 20, 1);
            check(columns, new DensityVolume(1, 5, 1, 0, -24, 0, 4, 8, 4), -4, 19, 1);
            check(columns, new DensityVolume(1, 5, 1, 0, -16, 0, 4, 4, 4), -4, 19, 1);
            check(columns, new DensityVolume(1, 3, 1, 0, -16, 0, 4, 8, 4), -4, 19, 1);
            assertEquals(28, noise.calls);
            var other = new Probe(5).sampler();
            check(RingPreviewColumns.forVolume(other, false, VOLUME), VOLUME, -4, 19, 5);
            for (int x = 0; x < 20; x++) check(columns, VOLUME, x, 19, 1);
            check(columns, VOLUME, -4, 19, 1);
            assertEquals(133, noise.calls);
            return null;
        });
    }

    @Test void customSamplersAndOversizedInputsBypassReuse() {
        DensitySampler contextual = new DensitySampler() {
            public float sampleValue(SamplerContext context, int x, int y, int z) { throw new AssertionError(); }
            public void sampleVolume(SamplerContext context, DensityBuffer buffer, DensityVolume volume) {
                throw new AssertionError();
            }
        };
        RingPreviewColumns.during(SHORT, RingTerrainPreviewStage.ULTRA, () -> {
            assertNull(RingPreviewColumns.forVolume(contextual, false, VOLUME));
            var tall = new DensityVolume(1, 513, 1, 0, -24, 0);
            assertNull(RingPreviewColumns.forVolume(new Probe(1).sampler(), false, tall));
            for (int i = 0; i < 64; i++)
                assertNotNull(RingPreviewColumns.forVolume(new Probe(i).sampler(), false, VOLUME));
            assertNull(RingPreviewColumns.forVolume(new Probe(65).sampler(), false, VOLUME));
            return null;
        });
    }

    private static void check(RingPreviewColumns.Columns table, DensityVolume volume, int x, int z, int bias) {
        DensityBuffer data = DensityBuffer.createUnpooled(volume.sizeY() + 2);
        assertEquals(2 + volume.sizeY(), table.write(SamplerContext.EMPTY_UNCACHED, data, 2, volume, x, z));
        for (int y = 0; y < volume.sizeY(); y++)
            assertEquals((float)(bias + 100 * x + 7 * volume.blockY(y) + z), data.get(y + 2));
    }

    private static final class Probe implements Noise {
        private final int bias;
        private int calls;
        Probe(int bias) { this.bias = bias; }
        NoiseFunction.Sampler sampler() { return new NoiseFunction.Sampler(this, 1, 1); }
        @Override public Interval range() { return Interval.INFINITE; }
        @Override public float get(double x, double z) { throw new AssertionError(); }
        @Override public float get(double x, double y, double z) {
            calls++;
            return (float)(bias + 100 * x + 7 * y + z);
        }
    }
}

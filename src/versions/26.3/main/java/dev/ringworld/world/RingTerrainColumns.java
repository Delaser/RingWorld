package dev.ringworld.world;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;
import net.minecraft.world.level.levelgen.densityfunction.op.LerpFunction;
import net.minecraft.world.level.levelgen.synth.NoiseStack;

import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * Neighbouring full-height chunks share their outer density samples. Each compiled
 * pure noise leaf owns its own small table. A collision, eviction or concurrent
 * duplicate can only cause a resample. Values never refer to a worker buffer.
 */
final class RingTerrainColumns {
    private static final int STRIP = 128;
    private static final int EDGE = 4;
    private static final int HEIGHT = 49;
    private final AtomicReferenceArray<Column> columns = new AtomicReferenceArray<>(3 * STRIP);
    private final DensitySampler sampler;

    private RingTerrainColumns(DensitySampler sampler) {
        this.sampler = sampler;
    }

    static RingTerrainColumns create(DensitySampler sampler, boolean blended) {
        // Only vanilla's specialized Perlin stacks and fixed blend are pointwise.
        // Leave generic stacks, shifted functions and replacement samplers untouched.
        boolean perlin = sampler instanceof NoiseFunction.Sampler leaf && leaf.noise() instanceof NoiseStack stack
                && stack.getClass() != NoiseStack.class && stack.getClass().getNestHost() == NoiseStack.class;
        if (perlin || (blended && sampler instanceof LerpFunction.Sampler)) {
            return new RingTerrainColumns(sampler);
        }
        return null;
    }

    static boolean supports(DensityVolume volume) {
        return volume.sizeX() == EDGE + 1 && volume.sizeZ() == EDGE + 1 && volume.sizeY() == HEIGHT
                && (volume.minBlockX() & 15) == 0 && (volume.minBlockZ() & 15) == 0
                && volume.stepBlockX() == 4 && volume.stepBlockZ() == 4 && volume.stepBlockY() == 8;
    }

    /** Keep two X boundaries across a 512-block band plus nearby Z boundaries.
     * Slots are hints. Exact mapped coordinates and vertical origin decide reuse. */
    static int slot(int sourceX, int sourceZ) {
        if ((sourceX & 15) == 0) {
            int strip = (sourceX >>> 4) & 1;
            return strip * STRIP + ((sourceZ >>> 2) & (STRIP - 1));
        }
        if ((sourceZ & 15) != 0) return -1;
        return 2 * STRIP + ((sourceX >>> 2) & 15) * 8 + ((sourceZ >>> 4) & 7);
    }

    int write(SamplerContext context, DensityBuffer output, int offset,
              DensityVolume volume, int x, int z, int slot) {
        int y0 = volume.minBlockY();
        Column found = columns.getAcquire(slot);
        if (found != null && found.x == x && found.z == z && found.minY == y0) {
            for (float value : found.values) output.set(offset++, value);
            return offset;
        }
        float[] values = new float[HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            float value = sampler.sampleValue(context, x, volume.blockY(y), z);
            output.set(offset++, value);
            values[y] = value;
        }
        columns.setRelease(slot, new Column(x, z, y0, values));
        return offset;
    }

    private record Column(int x, int z, int minY, float[] values) { }
}

package dev.ringworld.world;

import net.minecraft.world.level.levelgen.densityfunction.DensityBuffer;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.generator.NoiseFunction;

import java.util.IdentityHashMap;
import java.util.function.Supplier;

/** Nearby height queries revisit the corners of the same coarse noise cells.
 * Keep just a few vertical runs per pure sampler during a dense seed preview. */
final class RingPreviewColumns {
    private static final ScopedValue<RingPreviewColumns> ACTIVE = ScopedValue.newInstance();
    private static final int MAX_SAMPLERS = 64;
    private static final int MAX_HEIGHT = 512;
    private static final int SLOTS = 8;

    private final Thread owner = Thread.currentThread();
    private final IdentityHashMap<DensitySampler, Columns> tables = new IdentityHashMap<>();

    private RingPreviewColumns() { }

    static <T> T during(RingGeometry geometry, RingTerrainPreviewStage stage, Supplier<T> action) {
        // Widely spaced samples have no neighbouring corners to reuse.
        if (geometry.circumferenceBlocks() >= 8 * stage.terrainColumns()) return action.get();
        return ScopedValue.where(ACTIVE, new RingPreviewColumns()).call(action::get);
    }

    static Columns forVolume(DensitySampler sampler, boolean blended, DensityVolume volume) {
        if (!ACTIVE.isBound()) return null;
        // A shifted function may read the current sampler context. Only
        // unshifted noise and the fixed vanilla blended noise are pointwise.
        if (!(sampler instanceof NoiseFunction.Sampler) && !blended) return null;
        RingPreviewColumns cache = ACTIVE.get();
        if (cache.owner != Thread.currentThread() || volume.sizeY() > MAX_HEIGHT) return null;
        Columns columns = cache.tables.get(sampler);
        if (columns == null && cache.tables.size() < MAX_SAMPLERS) {
            columns = new Columns(sampler);
            cache.tables.put(sampler, columns);
        }
        return columns;
    }

    static final class Columns {
        private final DensitySampler sampler;
        private final int[] xs = new int[SLOTS], zs = new int[SLOTS];
        private final int[] minY = new int[SLOTS], step = new int[SLOTS], size = new int[SLOTS];
        private final float[][] values = new float[SLOTS][];
        private int next;

        private Columns(DensitySampler sampler) {
            this.sampler = sampler;
        }

        int write(SamplerContext context, DensityBuffer output, int offset,
                  DensityVolume volume, int x, int z) {
            int n = volume.sizeY(), y0 = volume.minBlockY(), dy = volume.stepBlockY();
            for (int i = 0; i < SLOTS; i++) {
                if (xs[i] != x || zs[i] != z || size[i] != n || minY[i] != y0 || step[i] != dy) continue;
                float[] column = values[i];
                for (int y = 0; y < n; y++) output.set(offset++, column[y]);
                return offset;
            }
            int slot = next;
            next = (next + 1) % SLOTS;
            float[] column = values[slot];
            if (column == null || column.length < n) column = values[slot] = new float[n];
            size[slot] = 0;
            for (int y = 0; y < n; y++) {
                column[y] = sampler.sampleValue(context, x, volume.blockY(y), z);
                output.set(offset++, column[y]);
            }
            xs[slot] = x;
            zs[slot] = z;
            minY[slot] = y0;
            step[slot] = dy;
            size[slot] = n;
            return offset;
        }
    }
}

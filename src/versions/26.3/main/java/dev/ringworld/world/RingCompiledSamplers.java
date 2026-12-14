package dev.ringworld.world;

import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctionCompiler;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;

import java.util.Arrays;

/**
 * An aquifer asks the compiler for the same top-level splines for every
 * column. Walking their entire graph to hash a map key is expensive. Reuse
 * only the exact sampler returned for an identical compiler and rewritten
 * function. Unknown functions still go through vanilla's structural lookup.
 */
public final class RingCompiledSamplers {
    private static final int LIMIT = 32;
    private final RingNoiseRouter mapper;
    private volatile Entry[] entries = new Entry[0];

    public RingCompiledSamplers(RingNoiseRouter mapper) {
        this.mapper = mapper;
    }

    public RingNoiseRouter mapper() { return mapper; }

    public DensitySampler find(DensityFunctionCompiler compiler, DensityFunction function) {
        for (Entry entry : entries)
            if (entry.compiler == compiler && entry.function == function) return entry.sampler;
        return null;
    }

    // Compilation runs outside the lock. Vanilla already coalesces competing
    // misses. Publish a new immutable directory only once for each identity.
    public synchronized void remember(DensityFunctionCompiler compiler, DensityFunction function,
                                      DensitySampler sampler) {
        if (sampler == null || entries.length >= LIMIT || find(compiler, function) != null) return;
        Entry[] updated = Arrays.copyOf(entries, entries.length + 1);
        updated[entries.length] = new Entry(compiler, function, sampler);
        entries = updated;
    }

    private record Entry(DensityFunctionCompiler compiler, DensityFunction function, DensitySampler sampler) { }
}

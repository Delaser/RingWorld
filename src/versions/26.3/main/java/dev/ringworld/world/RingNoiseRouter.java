package dev.ringworld.world;

import dev.ringworld.world.RingMacroTerrain.Mode;
import com.mojang.serialization.MapCodec;
import java.util.IdentityHashMap;
import net.minecraft.util.Interval;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.densityfunction.*;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;

/** Rewrites noise leaves before 26.3 compiles and caches their samplers. */
public final class RingNoiseRouter implements DfRewriteRule {
    private final RingGeometry geometry;
    private final int mapping;
    private final RingWorldGenerationSettings settings;
    private final long seed;
    private final int seaLevel;
    private final NoiseRouter router;
    private final RingNoiseCoordinates coordinates;
    private final RingMacroTerrain macro;
    private final IdentityHashMap<DensityFunction, DensityFunction> rewritten = new IdentityHashMap<>();

    public RingNoiseRouter(RingGeometry geometry, int mapping, RingWorldGenerationSettings settings,
                           long seed, int seaLevel, NoiseRouter router) {
        this.geometry = geometry; this.mapping = mapping; this.settings = settings;
        this.seed = seed; this.seaLevel = seaLevel; this.router = router;
        coordinates = RingNoiseCoordinates.forGeometry(geometry, mapping);
        macro = new RingMacroTerrain(geometry, seed, settings);
    }
    public RingMacroTerrain riverField() { return macro; }
    public void planRiver(net.minecraft.world.level.biome.Climate.Sampler climate) {
        macro.planRiver(seaLevel, climate);
    }
    public boolean matches(RingGeometry geometry, int mapping, RingWorldGenerationSettings settings,
                           long seed, int seaLevel, NoiseRouter router) {
        return this.geometry.equals(geometry) && this.mapping == mapping && this.settings.equals(settings)
                && this.seed == seed && this.seaLevel == seaLevel && this.router == router;
    }
    @Override public synchronized DensityFunction rewrite(DensityFunction original) {
        DensityFunction cached = rewritten.get(original);
        if (cached != null) return cached;
        DensityFunction input = DfRewriteRule.INLINE_REFERENCE.rewrite(original);
        DensityFunction result;
        if (input != original) result = rewrite(input);
        else if (input instanceof RingCoordinateDensityFunction
                || (mapping >= RingTerrainNoiseMapping.ANNULAR_COMPLETE_V2 && input instanceof BlendedNoise)) {
            // The whole noise leaf sees one transform, including its shift children.
            result = geometry.toroidal() ? new Periodic(input, geometry) : new Cylindrical(input, coordinates);
        } else result = input.rewriteChildren(this);
        if (!geometry.toroidal() && macro.active()) {
            if (original == router.finalDensity()) result = new Macro(result, macro, Mode.FINAL_DENSITY, seaLevel);
            else if (original == router.chunkSurfaceLevel()
                    && (settings.legacyRiver() || settings.layout() == RingWorldLayout.ARCHIPELAGO))
                result = new Macro(result, macro, Mode.SURFACE, seaLevel);
            else if (original == router.continents() && settings.layout() == RingWorldLayout.ARCHIPELAGO)
                result = new Macro(result, macro, Mode.CONTINENTS, seaLevel);
        }
        rewritten.put(original, result);
        return result;
    }

    // Crossfade the vanilla noise leaves only in the final 96 blocks of each
    // period. At a corner all four images contribute. The seam has zero blend
    // derivative, and the same function drives volume and point sampling.
    private record Periodic(DensityFunction input, RingGeometry ring) implements DensityFunction {
        private static float weight(int distance) {
            float t = Math.max(0, 1 - distance / 96f);
            return t * t * (3 - 2 * t);
        }
        @Override public DensitySampler compileSampler(CompileContext compiler) {
            var delegate = input.compileSampler(compiler);
            return new DensitySampler() {
                private float row(SamplerContext context, int x, int y, int z, float tx) {
                    float a = delegate.sampleValue(context, x, y, z);
                    if (tx == 0) return a;
                    float b = delegate.sampleValue(context, x - ring.circumferenceBlocks(), y, z);
                    return a + (b - a) * tx;
                }
                @Override public float sampleValue(SamplerContext context, int x, int y, int z) {
                    x = ring.wrapBlockX(x);
                    z = ring.wrapBlockZ(z);
                    float tx = weight(ring.circumferenceBlocks() - x);
                    float tz = weight(ring.widthBlocks() - z);
                    return sample(context, x, y, z, tx, tz);
                }
                private float sample(SamplerContext context, int x, int y, int z, float tx, float tz) {
                    float a = row(context, x, y, z, tx);
                    if (tz == 0) return a;
                    float b = row(context, x, y, z - ring.widthBlocks(), tx);
                    return a + (b - a) * tz;
                }
                @Override public void sampleVolume(SamplerContext context, DensityBuffer output, DensityVolume volume) {
                    int i = 0;
                    for (int z = 0; z < volume.sizeZ(); z++) {
                        int bz = ring.wrapBlockZ(volume.blockZ(z));
                        float tz = weight(ring.widthBlocks() - bz);
                        for (int x = 0; x < volume.sizeX(); x++) {
                            int bx = ring.wrapBlockX(volume.blockX(x));
                            float tx = weight(ring.circumferenceBlocks() - bx);
                            for (int y = 0; y < volume.sizeY(); y++)
                                output.set(i++, sample(context, bx, volume.blockY(y), bz, tx, tz));
                        }
                    }
                }
            };
        }
        @Override public DensityFunction rewriteChildren(DfRewriteRule rule) {
            return new Periodic(input.rewriteChildren(rule), ring);
        }
        @Override public Interval range() { return input.range(); }
        @Override public int domainAxes() { return input.domainAxes() | AXIS_X | AXIS_Z; }
        @Override public MapCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException("Runtime-only periodic sampler");
        }
    }

    private record Cylindrical(DensityFunction input, RingNoiseCoordinates coordinates) implements DensityFunction {
        @Override public DensitySampler compileSampler(CompileContext compiler) {
            DensitySampler delegate = input.compileSampler(compiler);
            var edges = RingTerrainColumns.create(delegate, input instanceof BlendedNoise);
            return new DensitySampler() {
                @Override public float sampleValue(SamplerContext context, int x, int y, int z) {
                    return delegate.sampleValue(context, coordinates.noiseX(x, z), y, coordinates.noiseZ(x, z));
                }
                @Override public void sampleVolume(SamplerContext context, DensityBuffer output, DensityVolume volume) {
                    var columns = RingPreviewColumns.forVolume(delegate, input instanceof BlendedNoise, volume);
                    boolean sharedEdges = columns == null && edges != null && RingTerrainColumns.supports(volume);
                    int index = 0;
                    for (int z = 0; z < volume.sizeZ(); z++) for (int x = 0; x < volume.sizeX(); x++) {
                        int sourceX = volume.blockX(x), sourceZ = volume.blockZ(z);
                        int mappedX = coordinates.noiseX(sourceX, sourceZ), mappedZ = coordinates.noiseZ(sourceX, sourceZ);
                        if (columns != null) {
                            index = columns.write(context, output, index, volume, mappedX, mappedZ);
                            continue;
                        }
                        int slot = sharedEdges ? RingTerrainColumns.slot(sourceX, sourceZ) : -1;
                        if (slot >= 0) {
                            index = edges.write(context, output, index, volume, mappedX, mappedZ, slot);
                            continue;
                        }
                        for (int y = 0; y < volume.sizeY(); y++)
                            output.set(index++, delegate.sampleValue(context, mappedX, volume.blockY(y), mappedZ));
                    }
                }
            };
        }
        @Override public DensityFunction rewriteChildren(DfRewriteRule rule) {
            return new Cylindrical(input.rewriteChildren(rule), coordinates);
        }
        @Override public Interval range() { return input.range(); }
        @Override public int domainAxes() {
            int axes = input.domainAxes();
            // Cylindrical X and Z both depend on the two intrinsic coordinates.
            return (axes & (AXIS_X | AXIS_Z)) == 0 ? axes : axes | AXIS_X | AXIS_Z;
        }
        @Override public MapCodec<? extends DensityFunction> codec() {
            throw new UnsupportedOperationException("Ring samplers are runtime-only");
        }
    }
    private record Macro(DensityFunction input, RingMacroTerrain macro, Mode mode, int seaLevel) implements DensityFunction {
        @Override public DensitySampler compileSampler(CompileContext compiler) {
            DensitySampler delegate = input.compileSampler(compiler);
            return new DensitySampler() {
                @Override public float sampleValue(SamplerContext context, int x, int y, int z) {
                    float base = delegate.sampleValue(context, x, y, z);
                    return (float)macro.adjust(mode, base, y, seaLevel, macro.landBias(x, z),
                            mode == Mode.CONTINENTS ? 0.0 : macro.riverInfluence(x, z), x, z);
                }
                @Override public void sampleVolume(SamplerContext context, DensityBuffer output, DensityVolume volume) {
                    delegate.sampleVolume(context, output, volume);
                    int index = 0;
                    for (int z = 0; z < volume.sizeZ(); z++) for (int x = 0; x < volume.sizeX(); x++) {
                        int bx = volume.blockX(x), bz = volume.blockZ(z);
                        double land = macro.landBias(bx, bz);
                        double river = mode == Mode.CONTINENTS ? 0.0 : macro.riverInfluence(bx, bz);
                        for (int y = 0; y < volume.sizeY(); y++, index++) {
                            output.set(index, (float)macro.adjust(mode, output.get(index), volume.blockY(y), seaLevel, land, river, bx, bz));
                        }
                    }
                }
            };
        }
        @Override public DensityFunction rewriteChildren(DfRewriteRule rule) { return new Macro(rule.rewrite(input), macro, mode, seaLevel); }
        @Override public Interval range() { return Interval.INFINITE; }
        @Override public int domainAxes() { return ALL_AXES; }
        @Override public MapCodec<? extends DensityFunction> codec() { throw new UnsupportedOperationException("Ring samplers are runtime-only"); }
    }
}

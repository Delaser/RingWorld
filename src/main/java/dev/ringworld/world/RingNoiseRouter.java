package dev.ringworld.world;

import dev.ringworld.world.RingMacroTerrain.Mode;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;

/** Applies cylindrical coordinates only at noise-consuming density leaves. */
public final class RingNoiseRouter {
    private RingNoiseRouter() { }

    public static NoiseRouter wrap(NoiseRouter router, RingGeometry geometry) {
        return wrap(router, geometry, RingTerrainNoiseMapping.CURRENT);
    }

    public static NoiseRouter wrap(NoiseRouter router, RingGeometry geometry, int mappingVersion) {
        return wrap(router, geometry, mappingVersion, false);
    }

    private static NoiseRouter wrap(NoiseRouter router, RingGeometry geometry, int mappingVersion,
                                    boolean legacyChildren) {
        if (geometry.toroidal()) {
            return router.mapAll(function -> function instanceof RingCoordinateDensityFunction
                    || function instanceof BlendedNoise ? new Periodic(function, geometry) : function);
        }
        var visitor = new CylindricalVisitor(RingNoiseCoordinates.forGeometry(geometry, mappingVersion), mappingVersion);
        return router.mapAll(legacyChildren ? visitor::mapLegacyChildren : visitor);
    }

    public static NoiseRouter wrap(NoiseRouter router, RingGeometry geometry, int mappingVersion,
                                   RingWorldGenerationSettings settings, long seed, int seaLevel) {
        return wrap(router, geometry, mappingVersion, settings, seed, seaLevel, null);
    }

    public static NoiseRouter wrap(NoiseRouter router, RingGeometry geometry, int mappingVersion,
                                   RingWorldGenerationSettings settings, long seed, int seaLevel,
                                   BiomeSource source) {
        boolean legacyChildren = source instanceof MultiNoiseBiomeSource multi && multi.stable(ResourceKey.create(
                Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST,
                Identifier.fromNamespaceAndPath("ringworld", "overworld_height_first")));
        NoiseRouter periodic = wrap(router, geometry, mappingVersion, legacyChildren);
        if (geometry.toroidal()) return periodic;
        RingMacroTerrain macro = new RingMacroTerrain(geometry, seed, settings);
        if (!macro.active()) return periodic;
        if (settings.valleyRiver()) {
            macro.planRiver(seaLevel, RingClimateSampler.create(periodic, java.util.List.of()));
        }
        return new NoiseRouter(
                periodic.barrierNoise(), periodic.fluidLevelFloodednessNoise(),
                periodic.fluidLevelSpreadNoise(), periodic.lavaNoise(),
                periodic.temperature(), periodic.vegetation(),
                settings.layout() == RingWorldLayout.ARCHIPELAGO
                        ? new MacroDensity(periodic.continents(), macro, Mode.CONTINENTS, seaLevel)
                        : periodic.continents(),
                periodic.erosion(), periodic.depth(), periodic.ridges(),
                settings.legacyRiver() || settings.layout() == RingWorldLayout.ARCHIPELAGO
                        ? new MacroDensity(periodic.preliminarySurfaceLevel(), macro, Mode.SURFACE, seaLevel)
                        : periodic.preliminarySurfaceLevel(),
                new MacroDensity(periodic.finalDensity(), macro, Mode.FINAL_DENSITY, seaLevel),
                periodic.veinToggle(), periodic.veinRidged(), periodic.veinGap());
    }

    /**
     * Cache and interpolation wrappers must continue receiving the real
     * NoiseChunk object: several vanilla optimizations and the aquifer
     * grid rely on that identity and its local coordinates. Only functions
     * which actually consume horizontal coordinates are wrapped.
     */
    // Crossfade the last 96 blocks of each period. At a corner all four images contribute.
    private record Periodic(DensityFunction delegate, RingGeometry ring) implements DensityFunction {
        private static double weight(int distance) {
            double t = Math.max(0, 1 - distance / 96.0);
            return t * t * (3 - 2 * t);
        }

        private double row(FunctionContext p, int x, int z, double tx) {
            double lo = delegate.compute(RingDensityContexts.transformed(p, x, z));
            if (tx == 0) return lo;
            double hi = delegate.compute(RingDensityContexts.transformed(p, x - ring.circumferenceBlocks(), z));
            return lo + tx * (hi - lo);
        }

        @Override public double compute(FunctionContext p) {
            if (RingDensityContexts.isTransformed(p)) return delegate.compute(p);
            int x = ring.wrapBlockX(p.blockX()), z = ring.wrapBlockZ(p.blockZ());
            double tx = weight(ring.circumferenceBlocks() - x);
            double tz = weight(ring.widthBlocks() - z);
            double lo = row(p, x, z, tx);
            return tz == 0 ? lo : lo + tz * (row(p, x, z - ring.widthBlocks(), tx) - lo);
        }

        @Override public void fillArray(double[] values, ContextProvider provider) {
            provider.fillAllDirectly(values, this);
        }
        @Override public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new Periodic(delegate.mapAll(visitor), ring));
        }
        public DensityFunction mapChildren(Visitor visitor) {
            return new Periodic(visitor.apply(delegate), ring);
        }
        @Override public double minValue() { return delegate.minValue(); }
        @Override public double maxValue() { return delegate.maxValue(); }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return delegate.codec(); }
    }

    private record CylindricalVisitor(RingNoiseCoordinates coordinates, int mappingVersion)
            implements DensityFunction.Visitor {
        @Override
        public DensityFunction apply(DensityFunction function) {
            if (isCoordinateConsumer(function)) {
                return new CylindricalDensityFunction(function, coordinates);
            }
            return function;
        }

        // 26.2 walks mapChildren. Older simple wrappers can still have children that
        // are reachable only through mapAll. Pass the plain visitor into that traversal
        // so vanilla leaves are wrapped once and the compatibility step cannot recurse.
        DensityFunction mapLegacyChildren(DensityFunction function) {
            DensityFunction mapped = apply(function);
            return mapped == function && function instanceof DensityFunction.SimpleFunction
                    ? function.mapAll(this) : mapped;
        }

        private boolean isCoordinateConsumer(DensityFunction function) {
            return function instanceof RingCoordinateDensityFunction
                    || (mappingVersion >= RingTerrainNoiseMapping.ANNULAR_COMPLETE_V2
                    && function instanceof BlendedNoise);
        }
    }

    private record CylindricalDensityFunction(DensityFunction delegate, RingNoiseCoordinates coordinates)
            implements DensityFunction {
        @Override
        public double compute(FunctionContext pos) {
            return delegate.compute(transform(pos));
        }

        @Override
        public void fillArray(double[] values, ContextProvider applier) {
            delegate.fillArray(values, new TransformingApplier(applier, coordinates));
        }

        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new CylindricalDensityFunction(delegate.mapAll(visitor), coordinates));
        }

        // 26.2's recursive visitor owns traversal; this method maps only the
        // immediate child. Older ABIs use mapAll above and never call it.
        public DensityFunction mapChildren(Visitor visitor) {
            return new CylindricalDensityFunction(visitor.apply(delegate), coordinates);
        }

        @Override public double minValue() { return delegate.minValue(); }
        @Override public double maxValue() { return delegate.maxValue(); }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return delegate.codec(); }

        private FunctionContext transform(FunctionContext source) {
            if (RingDensityContexts.isTransformed(source)) return source;
            int sourceX = source.blockX();
            int sourceZ = source.blockZ();
            return RingDensityContexts.transformed(source, coordinates.noiseX(sourceX, sourceZ),
                    coordinates.noiseZ(sourceX, sourceZ));
        }
    }

    private record TransformingApplier(DensityFunction.ContextProvider delegate, RingNoiseCoordinates coordinates)
            implements DensityFunction.ContextProvider {
        @Override
        public DensityFunction.FunctionContext forIndex(int index) {
            DensityFunction.FunctionContext source = delegate.forIndex(index);
            if (RingDensityContexts.isTransformed(source)) return source;
            int sourceX = source.blockX();
            int sourceZ = source.blockZ();
            return RingDensityContexts.transformed(source, coordinates.noiseX(sourceX, sourceZ),
                    coordinates.noiseZ(sourceX, sourceZ));
        }

        @Override
        public void fillAllDirectly(double[] densities, DensityFunction function) {
            delegate.fillAllDirectly(densities, new CylindricalDensityFunction(function, coordinates));
        }
    }


    public static RingMacroTerrain riverField(NoiseRouter router) {
        return ((MacroDensity)router.finalDensity()).macro();
    }

    /** Runtime-only outer policy; the saved generator codec remains vanilla. */
    private record MacroDensity(DensityFunction delegate, RingMacroTerrain macro, Mode mode, int seaLevel)
            implements DensityFunction {
        @Override
        public double compute(FunctionContext pos) {
            double base = delegate.compute(pos);
            int x = pos.blockX(), z = pos.blockZ();
            return macro.adjust(mode, base, mode == Mode.FINAL_DENSITY ? pos.blockY() : 0, seaLevel,
                    macro.landBias(x, z), mode == Mode.CONTINENTS ? 0.0 : macro.riverInfluence(x, z), x, z);
        }

        @Override
        public void fillArray(double[] values, ContextProvider provider) {
            delegate.fillArray(values, provider);
            // Context providers need not be column-major. Reuse coordinates
            // only while contiguous samples actually have matching X and Z.
            int lastX = 0, lastZ = 0;
            double land = 0.0, river = 0.0;
            for (int index = 0; index < values.length; index++) {
                FunctionContext pos = provider.forIndex(index);
                int x = pos.blockX(), z = pos.blockZ();
                if (index == 0 || lastX != x || lastZ != z) {
                    land = macro.landBias(x, z);
                    if (mode != Mode.CONTINENTS) river = macro.riverInfluence(x, z);
                    lastX = x;
                    lastZ = z;
                }
                values[index] = macro.adjust(mode, values[index], mode == Mode.FINAL_DENSITY ? pos.blockY() : 0,
                        seaLevel, land, river, x, z);
            }
        }

        @Override public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new MacroDensity(delegate.mapAll(visitor), macro, mode, seaLevel));
        }
        public DensityFunction mapChildren(Visitor visitor) {
            return new MacroDensity(visitor.apply(delegate), macro, mode, seaLevel);
        }
        @Override public double minValue() { return Double.NEGATIVE_INFINITY; }
        @Override public double maxValue() { return Double.POSITIVE_INFINITY; }
        @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return delegate.codec(); }
    }

}

package dev.ringworld.mixin;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.world.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunction;
import net.minecraft.world.level.levelgen.densityfunction.DensityFunctionCompiler;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
/** 26.3 routes terrain, climate, aquifer, ore and material functions here. */
@Mixin(RandomState.class)
abstract class ChunkNoiseSamplerMixin implements RingRandomStateAccess {
    @Unique private volatile RingCompiledSamplers ringworld$samplers;
    @Override public synchronized void ringworld$configureNoise(RingGeometry geometry, int mapping,
            RingWorldGenerationSettings settings, long seed, int seaLevel, NoiseRouter router) {
        if (ringworld$samplers != null && ringworld$samplers.mapper().matches(
                geometry, mapping, settings, seed, seaLevel, router)) return;
        RingNoiseRouter mapper = new RingNoiseRouter(geometry, mapping, settings, seed, seaLevel, router);
        ringworld$samplers = new RingCompiledSamplers(mapper);
        // Compile the actual periodic biome samplers before planning the route.
        if (settings.valleyRiver()) mapper.planRiver(RingClimateSampler.create((RandomState)(Object)this));
    }
    @Override public RingMacroTerrain ringworld$riverField() {
        return ringworld$samplers.mapper().riverField();
    }
    @ModifyVariable(method = "getSampler", at = @At("HEAD"), argsOnly = true)
    private DensityFunction ringworld$periodicFunction(DensityFunction function) {
        RingCompiledSamplers samplers = ringworld$samplers;
        return samplers == null ? function : samplers.mapper().rewrite(function);
    }

    // An optional optimization of the vanilla compiler lookup. The coordinate
    // rewrite above remains mandatory even if a mod replaces the entire call.
    @WrapOperation(method = "getSampler", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/densityfunction/DensityFunctionCompiler;"
                    + "getSampler(Lnet/minecraft/world/level/levelgen/densityfunction/DensityFunction;)"
                    + "Lnet/minecraft/world/level/levelgen/densityfunction/DensitySampler;"))
    private DensitySampler ringworld$compiledSampler(DensityFunctionCompiler compiler, DensityFunction function,
                                                     Operation<DensitySampler> original) {
        RingCompiledSamplers samplers = ringworld$samplers;
        if (samplers == null || compiler.getClass() != DensityFunctionCompiler.class)
            return original.call(compiler, function);
        DensitySampler result = samplers.find(compiler, function);
        if (result != null) return result;
        result = original.call(compiler, function);
        samplers.remember(compiler, function, result);
        return result;
    }
}

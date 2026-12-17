package dev.ringworld.mixin;

import dev.ringworld.world.RingSurfaceSamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/** Covers biome surface-rule threshold noises that bypass {@code SurfaceSystem} helpers. */
@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$NoiseThresholdConditionSource$1NoiseThresholdCondition")
abstract class SurfaceNoiseThresholdMixin {
    @Redirect(method = "compute",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D"))
    private double ringworld$mapThresholdNoise(NormalNoise noise, double x, double y, double z) {
        RingSurfaceSamplingContext.Coordinates mapped = RingSurfaceSamplingContext.mapScaled(x, z, 1.0);
        return noise.getValue(mapped.x(), y, mapped.z());
    }
}

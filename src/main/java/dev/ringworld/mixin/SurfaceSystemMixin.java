package dev.ringworld.mixin;

import dev.ringworld.world.RingSurfaceSamplingContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.SurfaceSystem;

/** Redirects vanilla surface-only noise/random coordinates through the saved ring mapping. */
@Mixin(SurfaceSystem.class)
abstract class SurfaceSystemMixin {
    @Redirect(method = {"getSurfaceDepth", "getSurfaceSecondary", "getBand"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D"))
    private double ringworld$mapUnitNoise(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 1.0);
    }

    @Redirect(method = "erodedBadlandsExtension",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D", ordinal = 0))
    private double ringworld$mapBadlandsSurface(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 1.0);
    }

    @Redirect(method = "erodedBadlandsExtension",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D", ordinal = 1))
    private double ringworld$mapBadlandsPillar(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 0.2);
    }

    @Redirect(method = "erodedBadlandsExtension",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D", ordinal = 2))
    private double ringworld$mapBadlandsRoof(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 0.75);
    }

    @Redirect(method = "frozenOceanExtension",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D", ordinal = 0))
    private double ringworld$mapIcebergSurface(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 1.0);
    }

    @Redirect(method = "frozenOceanExtension",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D", ordinal = 1))
    private double ringworld$mapIcebergPillar(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 1.28);
    }

    @Redirect(method = "frozenOceanExtension",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/synth/NormalNoise;getValue(DDD)D", ordinal = 2))
    private double ringworld$mapIcebergRoof(NormalNoise noise, double x, double y, double z) {
        return ringworld$sampleNoise(noise, x, y, z, 1.17);
    }

    @Redirect(method = {"getSurfaceDepth", "frozenOceanExtension"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/PositionalRandomFactory;at(III)Lnet/minecraft/util/RandomSource;"))
    private RandomSource ringworld$mapSurfaceRandom(PositionalRandomFactory factory, int x, int y, int z) {
        RingSurfaceSamplingContext.BlockCoordinates mapped = RingSurfaceSamplingContext.mapBlock(x, z);
        return factory.at(mapped.x(), y, mapped.z());
    }

    private static double ringworld$sampleNoise(NormalNoise noise, double x, double y, double z, double scale) {
        RingSurfaceSamplingContext.Coordinates mapped = RingSurfaceSamplingContext.mapScaled(x, z, scale);
        return noise.getValue(mapped.x(), y, mapped.z());
    }
}

package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.chart.ChartClouds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Sodium 0.8 bypasses LevelRenderer's X argument and reads the camera directly. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.immediate.CloudRenderer", remap = false)
abstract class SodiumCloudMixin {
    @ModifyExpressionValue(method = "render", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;x()D"),
            @At(value = "INVOKE", target = "Lnet/minecraft/class_243;method_10216()D")
    }, require = 0, allow = 1)
    private double ringworld$continuousCloudX(double x) {
        return ChartClouds.cameraX(x);
    }
}

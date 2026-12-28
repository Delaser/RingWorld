package dev.ringworld.mixin;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the private address intact until the provider has transformed both endpoints. */
@Pseudo
@Mixin(targets = "org.valkyrienskies.mod.common.VSGameUtilsKt", remap = false)
abstract class ShipDistanceMixin {
    @Inject(method = {
            "squaredDistanceBetweenInclShips(Lnet/minecraft/world/level/Level;DDDDDD)D",
            "squaredDistanceBetweenInclShips(Lnet/minecraft/class_1937;DDDDDD)D"
    }, at = @At("RETURN"), cancellable = true, require = 0)
    private static void ringworld$physicalDistance(Level level, double x, double y, double z,
            double u, double v, double w, CallbackInfoReturnable<Double> cir) {
        double original = cir.getReturnValueD();
        double result = RingInteractionReach.shipDistance(level, x, y, z, u, v, w, original);
        if (result != original) cir.setReturnValue(result);
    }

    @Inject(method = {
            "squaredDistanceBetweenInclShips(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)D",
            "squaredDistanceBetweenInclShips(Lnet/minecraft/class_1937;Lnet/minecraft/class_243;Lnet/minecraft/class_243;Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;)D"
    }, at = @At("RETURN"), cancellable = true, require = 0)
    private static void ringworld$physicalVectorDistance(Level level, Vec3 a, Vec3 b,
            @Coerce Object operation, CallbackInfoReturnable<Double> cir) {
        if (operation != null) ringworld$physicalDistance(level, a.x, a.y, a.z, b.x, b.y, b.z, cir);
    }
}

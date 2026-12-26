package dev.ringworld.compat.physics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** The eye and ship must share a chart before Sable rotates the eye into plot space. */
@Mixin(value = Player.class, priority = 1500)
abstract class PhysicsReachMixin {
    @WrapOperation(method = "@ringworld:attachment(canInteractWithBlock)", at = {
            @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/Pose3d;transformPositionInverse(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/Pose3d;transformPositionInverse(Lnet/minecraft/class_243;)Lnet/minecraft/class_243;")
    },
            remap = false, require = 0)
    private Vec3 ringworld$localEye(@Coerce Object pose, Vec3 eye, Operation<Vec3> original) {
        double x = PhysicsPlotAdapter.attachmentX(pose, ((Player)(Object)this).level(), eye.x);
        return original.call(pose, x == eye.x ? eye : new Vec3(x, eye.y, eye.z));
    }
}

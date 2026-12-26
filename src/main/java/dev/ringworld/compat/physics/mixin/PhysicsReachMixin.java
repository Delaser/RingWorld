package dev.ringworld.compat.physics.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import net.minecraft.world.entity.player.Player;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.phys.AABB;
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
        return original.call(pose, PhysicsPlotAdapter.attachment(pose, ((Player)(Object)this).level(), eye));
    }

    // This provider replaces the union itself. Only after its transformation
    // does the seat have world coordinates that can be compared with the rider.
    @ModifyExpressionValue(method = "@ringworld:attachment(fixRidingBoundingBox)", at = {
            @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/BoundingBox3d;toMojang()Lnet/minecraft/world/phys/AABB;"),
            @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/BoundingBox3d;toMojang()Lnet/minecraft/class_238;")
    }, remap = false, require = 0, allow = 1)
    private AABB ringworld$physicalSeat(AABB box) {
        Player rider = (Player) (Object) this;
        return RingWorldServer.localHitbox(rider.level(), box, rider.position());
    }
}

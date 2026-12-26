package dev.ringworld.compat.physics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.phys.Vec3;

/** Encode tracked entities in the actual moving frame before sending a local position. */
@Mixin(value = ServerEntity.class, priority = 1500)
abstract class PhysicsPassengerMixin {
    @WrapOperation(method = "@ringworld:attachment(pre)", at = {
            @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/Pose3dc;transformPositionInverse(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"),
            @At(value = "INVOKE",
                    target = "Ldev/ryanhcode/sable/companion/math/Pose3dc;transformPositionInverse(Lnet/minecraft/class_243;)Lnet/minecraft/class_243;")
    },
            remap = false, require = 0)
    private Vec3 ringworld$encodeInNearestFrame(@Coerce Object pose, Vec3 point, Operation<Vec3> original) {
        var entity = ((PhysicsTrackedEntity) (Object) this).ringworld$trackedEntity();
        return original.call(pose, PhysicsPlotAdapter.attachment(pose, entity.level(), point));
    }
}

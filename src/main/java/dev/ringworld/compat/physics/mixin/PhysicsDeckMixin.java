package dev.ringworld.compat.physics.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.compat.physics.PhysicsPlotAdapter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerPlayer;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Sable's player tick takes the difference between a box centre and that
 * centre carried through the previous/current poses. When the feet cross
 * first, rotating an unwrapped offset can turn a metre into a whole lap.
 * Work only on temporary vectors, never on a shared pose or the stored player.
 */
@Mixin(value = ServerPlayer.class, priority = 1500)
abstract class PhysicsDeckMixin {
    @WrapOperation(method = "@ringworld:attachment(tick)", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/companion/math/Pose3dc;transformPositionInverse(Lorg/joml/Vector3dc;Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"),
            remap = false, require = 0)
    private Vector3d ringworld$previousFrame(@Coerce Object pose, Vector3dc center, Vector3d out,
                                              Operation<Vector3d> original) {
        var player = (ServerPlayer)(Object)this;
        return original.call(pose, PhysicsPlotAdapter.attachment(pose, player.level(), center), out);
    }

    @ModifyExpressionValue(method = "@ringworld:attachment(tick)", at = @At(value = "INVOKE",
            target = "Ldev/ryanhcode/sable/companion/math/Pose3dc;transformPosition(Lorg/joml/Vector3d;)Lorg/joml/Vector3d;"),
            remap = false, require = 0)
    private Vector3d ringworld$currentFrame(Vector3d point) {
        var p = (ServerPlayer)(Object)this;
        var world = p.serverLevel();
        if (PhysicsPlotAdapter.active() && RingWorldServer.periodic(world)) {
            PhysicsPlotAdapter.placeNear(point, RingWorldServer.geometryFor(world), p.getX(), p.getZ());
        }
        return point;
    }
}

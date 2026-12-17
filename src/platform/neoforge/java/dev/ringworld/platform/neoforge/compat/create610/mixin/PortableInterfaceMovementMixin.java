package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Measure extension and the point of closest approach in the moving actor's chart. */
@Mixin(targets = "com.simibubi.create.content.contraptions.actors.psi.PortableStorageInterfaceMovement", remap = false)
abstract class PortableInterfaceMovementMixin {
    @ModifyExpressionValue(method = {"findInterface", "tick"}, at = @At(value = "INVOKE",
            target = "Lnet/createmod/catnip/math/VecHelper;getCenterOf(Lnet/minecraft/core/Vec3i;)"
                    + "Lnet/minecraft/world/phys/Vec3;"), require = 2, allow = 2)
    private Vec3 ringworld$dockCenter(Vec3 center, MovementContext actor) {
        return RingWorldServer.nearestServerPosition(actor.world, center, actor.position);
    }
}

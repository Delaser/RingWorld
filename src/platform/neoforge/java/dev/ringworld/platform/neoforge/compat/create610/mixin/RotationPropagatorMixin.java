package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Direction, adjacency and speed-controller checks all use the same local displacement. */
@Mixin(targets = "com.simibubi.create.content.kinetics.RotationPropagator", remap = false)
abstract class RotationPropagatorMixin {
    @ModifyExpressionValue(method = {"getRotationSpeedModifier", "getConveyedSpeed", "isConnected"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;"
                    + "subtract(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/core/BlockPos;"),
            require = 4, allow = 4)
    private static BlockPos ringworld$connectionDelta(BlockPos delta,
            @Local(argsOnly = true, ordinal = 0) KineticBlockEntity source) {
        return RingWorldServer.localDisplacement(((BlockEntity) (Object) source).getLevel(), delta);
    }
}

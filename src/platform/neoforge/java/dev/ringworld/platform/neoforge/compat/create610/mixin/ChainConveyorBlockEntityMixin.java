package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Store inverse short links at the two hubs and use those same offsets for power and removal. */
@Mixin(targets = "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorBlockEntity", remap = false)
abstract class ChainConveyorBlockEntityMixin {
    @ModifyExpressionValue(method = {"addConnectionTo", "removeConnectionTo", "propagateRotationTo"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;"
                    + "subtract(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/core/BlockPos;"),
            require = 3, allow = 3)
    private BlockPos ringworld$chainDelta(BlockPos delta) {
        return RingWorldServer.localDisplacement(((BlockEntity) (Object) this).getLevel(), delta);
    }
}

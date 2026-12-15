package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keep both packet addresses intact. Only the range, chain cost and drop offset are relative. */
@Mixin(targets = "com.simibubi.create.content.kinetics.chainConveyor.ChainConveyorConnectionPacket", remap = false)
abstract class ChainConveyorPacketMixin {
    private static final String APPLY = "applySettings(Lnet/minecraft/server/level/ServerPlayer;"
            + "Lcom/simibubi/create/content/kinetics/chainConveyor/ChainConveyorBlockEntity;)V";

    @WrapOperation(method = APPLY, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;closerThan(Lnet/minecraft/core/Vec3i;D)Z"),
            require = 1, allow = 1)
    private boolean ringworld$chainRange(BlockPos first, Vec3i other, double range, Operation<Boolean> original,
            @Local(argsOnly = true) ServerPlayer player) {
        BlockPos delta = RingWorldServer.localDisplacement(player.level(), ((BlockPos) other).subtract(first));
        return original.call(first, first.offset(delta), range);
    }

    @ModifyExpressionValue(method = APPLY, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/BlockPos;subtract(Lnet/minecraft/core/Vec3i;)Lnet/minecraft/core/BlockPos;"),
            require = 3, allow = 3)
    private BlockPos ringworld$chainCostDelta(BlockPos delta, @Local(argsOnly = true) ServerPlayer player) {
        return RingWorldServer.localDisplacement(player.level(), delta);
    }
}

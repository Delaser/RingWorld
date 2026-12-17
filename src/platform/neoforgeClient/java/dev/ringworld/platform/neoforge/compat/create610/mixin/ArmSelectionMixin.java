package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingBlockCoordinates;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Check the clicked target against the server's arm position in one local chart. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPointHandler", remap = false)
abstract class ArmSelectionMixin {
    @ModifyExpressionValue(method = "flushSettings(Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/kinetics/mechanicalArm/"
                    + "ArmInteractionPoint;getPos()Lnet/minecraft/core/BlockPos;"), require = 1, allow = 1)
    private static BlockPos ringworld$rangeTarget(BlockPos clicked, BlockPos arm) {
        var ring = ClientRingState.geometry();
        return ring == null ? clicked : RingBlockCoordinates.nearestImageBlockPos(clicked, arm.getX(), ring);
    }
}

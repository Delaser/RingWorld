package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingBlockCoordinates;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the packet's arm address canonical. Only its relative attachment uses the nearest image. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint", remap = false)
abstract class ArmPointOffsetMixin {
    @Shadow protected Level level;

    @ModifyExpressionValue(method = "serialize(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/nbt/CompoundTag;",
            at = @At(value = "FIELD", target = "Lcom/simibubi/create/content/kinetics/mechanicalArm/"
                    + "ArmInteractionPoint;pos:Lnet/minecraft/core/BlockPos;"), require = 1, allow = 1)
    private BlockPos ringworld$relativeTarget(BlockPos clicked, BlockPos arm) {
        if (!(level instanceof ClientLevel world)) return clicked;
        var ring = ClientRingState.geometry(world);
        return ring == null ? clicked : RingBlockCoordinates.nearestImageBlockPos(clicked, arm.getX(), ring);
    }
}

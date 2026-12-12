package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingBlockCoordinates;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Project the stored pulley into the player's chart only for Create's preview. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.belt.item.BeltConnectorHandler", remap = false)
abstract class BeltConnectorHandlerMixin {
    @ModifyExpressionValue(method = "tick()V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/nbt/NbtUtils;readBlockPos(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/core/BlockPos;"),
            require = 1, allow = 1)
    private static BlockPos ringworld$localPulley(BlockPos original) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null || client.level.dimension() != Level.OVERWORLD)
            return original;
        var ring = ClientRingState.geometry();
        return ring == null ? original : RingBlockCoordinates.nearestImageBlockPos(original, client.player.getX(), ring);
    }
}

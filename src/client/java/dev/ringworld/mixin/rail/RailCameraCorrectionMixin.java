package dev.ringworld.mixin.rail;

import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingCameraSpace;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keep the packet codec and the controlled entity together after a genuine server correction. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.util.packet.ClientPacketHandlers", remap = false)
abstract class RailCameraCorrectionMixin {
    @ModifyVariable(method = "handleCameraMove(Lnet/minecraft/client/Minecraft;IDDDFFZ)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1, allow = 1)
    private static double ringworld$correctionX(double value, @Local(argsOnly = true) Minecraft client) {
        var eye = client.getCameraEntity();
        if (eye == null || eye == client.player) return value;
        return RingCameraSpace.x(ClientRingState.terrainGeometry(), value, eye.getX());
    }

    @ModifyVariable(method = "handleCameraMove(Lnet/minecraft/client/Minecraft;IDDDFFZ)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 2, require = 1, allow = 1)
    private static double ringworld$correctionZ(double value, @Local(argsOnly = true) Minecraft client) {
        var eye = client.getCameraEntity();
        if (eye == null || eye == client.player) return value;
        return RingCameraSpace.z(ClientRingState.terrainGeometry(), value, eye.getZ());
    }
}

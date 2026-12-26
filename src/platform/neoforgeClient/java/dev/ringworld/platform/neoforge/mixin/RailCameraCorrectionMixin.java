package dev.ringworld.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingCameraSpace;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the packet codec and the controlled entity together after a genuine server correction. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.util.packet.CameraMoveS2CPacket", remap = false)
abstract class RailCameraCorrectionMixin {
    @ModifyExpressionValue(method = "handle(Lnet/minecraft/client/player/LocalPlayer;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;getX(D)D"),
            require = 1, allow = 1)
    private double ringworld$correctionX(double value) {
        var client = Minecraft.getInstance();
        var eye = client.getCameraEntity();
        if (eye == null || eye == client.player) return value;
        return RingCameraSpace.x(ClientRingState.terrainGeometry(), value, eye.getX());
    }

    @ModifyExpressionValue(method = "handle(Lnet/minecraft/client/player/LocalPlayer;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;getZ(D)D"),
            require = 1, allow = 1)
    private double ringworld$correctionZ(double value) {
        var client = Minecraft.getInstance();
        var eye = client.getCameraEntity();
        if (eye == null || eye == client.player) return value;
        return RingCameraSpace.z(ClientRingState.terrainGeometry(), value, eye.getZ());
    }
}

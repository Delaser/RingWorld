package dev.ringworld.platform.neoforge.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingCameraSpace;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;

/** Keep the packet codec and the controlled entity together after a genuine server correction. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.util.packet.CameraMoveS2CPacket", remap = false)
abstract class RailCameraCorrectionMixin {
    @Shadow @Final private int id;

    // A long correction can put the eye outside all loaded chunks. The controller
    // normally moves its own cache in the next entity tick, which then cannot run.
    @Inject(method = "handle(Lnet/minecraft/client/player/LocalPlayer;)V", at = @At("TAIL"), require = 1, allow = 1)
    private void ringworld$moveCameraCache(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        var eye = client.getCameraEntity();
        if (!(eye instanceof RingCameraSpace.Secondary) || eye.getId() != id
                || eye.level() != client.level || eye.isRemoved() || ClientRingState.terrainGeometry() == null) return;
        RailCameraController.ringworld$setRenderPosition(eye);
        if (Math.abs(eye.xo - eye.getX()) >= 16 || Math.abs(eye.zo - eye.getZ()) >= 16) {
            eye.setOldPosAndRot();
        }
    }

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

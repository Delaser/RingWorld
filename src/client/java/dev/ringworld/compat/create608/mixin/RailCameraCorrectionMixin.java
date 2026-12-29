package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;
import dev.ringworld.world.RingCameraSpace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.railwayteam.railways.util.packet.CameraMovePacket", remap = false)
abstract class RailCameraCorrectionMixin {
    @Shadow @Final private int id;

    // A long correction can put the eye outside all loaded chunks. The controller
    // normally moves its own cache in the next entity tick, which then cannot run.
    @Inject(method = {"handle(Lnet/minecraft/client/Minecraft;)V", "handle(Lnet/minecraft/class_310;)V"}, at = @At("TAIL"), require = 1, allow = 1)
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

    @ModifyExpressionValue(method = {"handle(Lnet/minecraft/client/Minecraft;)V", "handle(Lnet/minecraft/class_310;)V"}, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;m_134129_(D)D"),
            @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;getX(D)D"),
            @At(value = "INVOKE", target = "Lnet/minecraft/class_2828$class_2830;method_12269(D)D")
    }, require = 1, allow = 1)
    private double ringworld$cameraX(double value) {
        var client = Minecraft.getInstance();
        var eye = client.getCameraEntity();
        if (eye == null || eye == client.player) return value;
        return RingCameraSpace.x(ClientRingState.terrainGeometry(), value, eye.getX());
    }

    @ModifyExpressionValue(method = {"handle(Lnet/minecraft/client/Minecraft;)V", "handle(Lnet/minecraft/class_310;)V"}, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;m_134146_(D)D"),
            @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/game/ServerboundMovePlayerPacket$PosRot;getZ(D)D"),
            @At(value = "INVOKE", target = "Lnet/minecraft/class_2828$class_2830;method_12274(D)D")
    }, require = 1, allow = 1)
    private double ringworld$cameraZ(double value) {
        var client = Minecraft.getInstance();
        var eye = client.getCameraEntity();
        if (eye == null || eye == client.player) return value;
        return RingCameraSpace.z(ClientRingState.terrainGeometry(), value, eye.getZ());
    }
}

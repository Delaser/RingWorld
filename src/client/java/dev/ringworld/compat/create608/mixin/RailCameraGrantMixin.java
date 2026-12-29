package dev.ringworld.compat.create608.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Preserve wire order for a granted camera and its first terrain packets. */
@Pseudo
@Mixin(targets = "com.railwayteam.railways.multiloader.PacketSet", remap = false)
abstract class RailCameraGrantMixin {
    @ModifyExpressionValue(method = "handleS2CPacket", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Ljava/util/function/Function;apply(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object ringworld$identifyGrant(Object packet, @Share("grant") LocalBooleanRef grant) {
        grant.set(packet != null && packet.getClass().getName().equals(
                "com.railwayteam.railways.util.packet.SetCameraViewPacket"));
        return packet;
    }

    @WrapOperation(method = "handleS2CPacket", require = 1, allow = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;execute(Ljava/lang/Runnable;)V"))
    private void ringworld$applyGrant(Minecraft client, Runnable action, Operation<Void> enqueue,
                                       @Share("grant") LocalBooleanRef grant) {
        // Use the mod's original handler, including entity lookup and dismount.
        // @Share belongs to this decode call only. Nothing survives a world change.
        if (grant.get() && client.isSameThread() && client.level != null && client.player != null
                && ClientRingState.terrainGeometry() != null) {
            action.run();
        } else {
            enqueue.call(client, action);
        }
    }
}

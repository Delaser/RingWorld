package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.world.RingAxisFlight;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(PlayerRenderer.class)
abstract class GlidingPlayerRotationMixin {
    // When look and motion are parallel the normalized horizontal dot can
    // round past either endpoint. A NaN here hides the entire gliding model.
    @ModifyArg(method = "setupRotations(Lnet/minecraft/client/player/AbstractClientPlayer;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;FFFF)V",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;acos(D)D", remap = false),
            index = 0, require = 1, allow = 1)
    private double ringworld$boundGlideCosine(double cosine) {
        return ClientRingState.geometry() == null ? cosine : RingAxisFlight.glideCosine(cosine);
    }
}

package dev.ringworld.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ringworld.client.RingDistortionTuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.20.1 composes the inverse view from angles instead of Camera.rotation(). */
@Mixin(GameRenderer.class)
abstract class AxisFlightViewMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;getXRot()F"))
    private void ringworld$rollView(float partial, long deadline, PoseStack stack, CallbackInfo ci) {
        if (Minecraft.getInstance().getCameraEntity() instanceof RingDistortionTuning.AxisView view) {
            float roll = view.ringworld$roll(partial);
            if (roll != 0) stack.mulPose(Axis.ZP.rotation(-roll));
        }
    }
}

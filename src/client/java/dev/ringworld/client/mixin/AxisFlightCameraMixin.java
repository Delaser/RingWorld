package dev.ringworld.client.mixin;

import dev.ringworld.client.RingDistortionTuning;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class AxisFlightCameraMixin {
    @Shadow private Entity entity;
    @Shadow @Final private Quaternionf rotation;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;

    @Inject(method = "setup", at = @At("TAIL"))
    private void ringworld$carryView(net.minecraft.world.level.BlockGetter level, Entity camera,
            boolean detached, boolean reversed, float partial, CallbackInfo ci) {
        if (!(entity instanceof RingDistortionTuning.AxisView view)) return;
        float roll = view.ringworld$roll(partial);
        if (roll == 0) return;
        // The legacy camera uses +Z forward and +X left.
        rotation.rotateZ(-roll);
        rotation.transform(0f, 1f, 0f, up);
        rotation.transform(1f, 0f, 0f, left);
    }
}

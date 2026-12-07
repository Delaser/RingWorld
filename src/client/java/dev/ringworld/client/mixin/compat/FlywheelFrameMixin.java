package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.FlywheelProjectionFrame;
import dev.engine_room.flywheel.api.backend.RenderContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "dev.engine_room.flywheel.backend.engine.uniform.FrameUniforms", remap = false)
abstract class FlywheelFrameMixin {
    @Inject(method = "update", at = @At("HEAD"))
    private static void ringworld$captureEngineFrame(RenderContext context, CallbackInfo ci) {
        FlywheelProjectionFrame.begin(context);
    }
}

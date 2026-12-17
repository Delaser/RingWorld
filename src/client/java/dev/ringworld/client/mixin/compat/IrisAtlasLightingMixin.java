package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.IrisAtlasTarget;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.IrisRenderingPipeline", remap = false)
abstract class IrisAtlasLightingMixin {
    @Inject(method = {"beginLevelRendering", "destroy"}, at = @At("HEAD"), require = 0)
    private void ringworld$clearPending(CallbackInfo ci) {
        dev.ringworld.client.RingShaderSupport.rendererDetected();
        IrisAtlasTarget.clear(this);
    }

    @Inject(method = "beginTranslucents", at = @At("RETURN"), require = 0)
    private void ringworld$drawLitAtlas(CallbackInfo ci) {
        IrisAtlasTarget.drawLit(this);
    }
}

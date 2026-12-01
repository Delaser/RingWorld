package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.LegacyTerrainUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.compat.sodium.impl.shader_overrides.IrisChunkShaderInterface", remap = false)
abstract class IrisTerrainUniformMixin {
    @Unique private final LegacyTerrainUniforms ringworld$uniforms = new LegacyTerrainUniforms();

    @Inject(method = "setupState", at = @At("RETURN"), require = 0)
    private void ringworld$bind(CallbackInfo ci) {
        ringworld$uniforms.bind(dev.ringworld.client.RingShaderSupport.enabled());
    }
}

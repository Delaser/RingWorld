package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.client.RingMinecraftClientAccess;
import dev.ringworld.client.RingShaderSupport;
import dev.ringworld.world.RingNearbyProjection;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.buffer.DrawUniforms;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CommonUniforms.class, remap = false)
abstract class IrisPackProjectionUniforms {
    @Inject(method = "addDrawUniforms", at = @At("RETURN"))
    private static void ringworld$register(DrawUniforms uniforms, CallbackInfo ci) {
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "ringworldPackLayout", () -> {
            var client = Minecraft.getInstance();
            var geometry = client.level == null || !RingShaderSupport.enabled() ? null : ClientRingState.geometry(client.level);
            if (geometry == null) return new Vector4f();
            return new Vector4f(1, geometry.circumferenceBlocks(), (float)geometry.surfaceReferenceY(),
                    (float)RingMinecraftClientAccess.camera(client).position().y);
        });
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "ringworldPackDistortion", () -> {
            var client = Minecraft.getInstance();
            var geometry = client.level == null || !RingShaderSupport.enabled() ? null : ClientRingState.geometry(client.level);
            if (geometry == null || !RingDistortionTuning.enabled()) return new Vector4f();
            var projection = RingNearbyProjection.create(geometry, RingMinecraftClientAccess.camera(client).position().y,
                    client.level.getMaxY() + 1, RingDistortionTuning.chunks());
            return new Vector4f(1, (float)projection.coreBlocks(), (float)projection.blendEnd(), (float)projection.referenceRadius());
        });
    }
}

package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingClientLodTuning;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.client.RingMinecraftClientAccess;
import dev.ringworld.client.RingShaderSupport;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.world.RingNearbyProjection;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CommonUniforms.class, remap = false)
abstract class IrisPackProjectionUniforms {
    // Iris 1.12 writes the world draw constants directly. Only composite and
    // compute passes evaluate suppliers on DrawUniforms. Register with the
    // frame holder so terrain and shadows read the same live camera values.
    @Inject(method = "addNonDynamicUniforms", at = @At("RETURN"))
    private static void ringworld$register(UniformHolder uniforms, IdMap ids, PackDirectives directives,
                                           FrameUpdateNotifier notifier, CallbackInfo ci) {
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
        uniforms.uniform4f(UniformUpdateFrequency.PER_FRAME, "ringworldCoverageRange", () -> {
            var client = Minecraft.getInstance();
            var geometry = client.level == null ? null : ClientRingState.geometry(client.level);
            if (geometry == null || !RingShaderSupport.useDeferredAtlas()
                    || RingMinecraftClientAccess.camera(client).getFogType() != FogType.NONE
                    || !RingSurfaceTextureRenderer.completeSurfaceReady()) return new Vector4f();
            var profile = RingClientLodTuning.profile(geometry, client.options.getEffectiveRenderDistance() * 16.0F);
            return new Vector4f((float)profile.liveFadeStartBlocks(), (float)profile.liveFadeEndBlocks(), 0, 0);
        });
    }
}

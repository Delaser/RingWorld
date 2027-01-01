package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingClientLodTuning;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.client.RingMinecraftClientAccess;
import dev.ringworld.client.RingShaderSupport;
import dev.ringworld.client.compat.IrisPhaseTarget;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.world.RingNearbyProjection;
import net.irisshaders.iris.gl.uniform.UniformHolder;
import net.irisshaders.iris.gl.uniform.UniformUpdateFrequency;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.shaderpack.IdMap;
import net.irisshaders.iris.shaderpack.properties.PackDirectives;
import net.irisshaders.iris.uniforms.CommonUniforms;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import static org.lwjgl.opengl.GL20.*;

@Mixin(value = ExtendedShader.class, remap = false)
abstract class IrisPackProjectionUniforms {
    @Unique private int ringworld$layout = -2, ringworld$distortion;
    @Unique private int ringworld$circumference = -1, ringworld$chunks = -1;
    @Unique private float ringworld$cameraY = Float.NaN, ringworld$referenceY;
    @Unique private int ringworld$worldTop;
    @Unique private int ringworld$coverage, ringworld$distance = -1;

    @Inject(method = "iris$setupState", at = @At("TAIL"))
    private void ringworld$view(CallbackInfo ci) {
        if (ringworld$layout == -2) {
            int id = ((ExtendedShader) (Object) this).getProgramId();
            ringworld$coverage = glGetUniformLocation(id, "ringworldCoverageRange");
            ringworld$layout = glGetUniformLocation(id, "ringworldPackLayout");
            ringworld$distortion = glGetUniformLocation(id, "ringworldPackDistortion");
        }
        if (ringworld$layout < 0) return;
        var mc = Minecraft.getInstance();
        var g = !dev.ringworld.client.RingShaderSupport.enabled() || mc.level == null ? null : ClientRingState.geometry(mc.level);
        int circ = g == null ? 0 : g.circumferenceBlocks();
        if (ringworld$coverage >= 0) {
            int distance = g != null && dev.ringworld.client.compat.IrisAtlasTarget.awaitingLitTerrain()
                    && RingMinecraftClientAccess.camera(mc).getFluidInCamera() == FogType.NONE
                    && RingSurfaceTextureRenderer.completeSurfaceReady()
                    ? mc.options.getEffectiveRenderDistance() : 0;
            if (distance != ringworld$distance || circ != ringworld$circumference) {
                if (distance > 0) {
                    var profile = RingClientLodTuning.profile(g, distance * 16.0F);
                    glUniform4f(ringworld$coverage, (float)profile.liveFadeStartBlocks(),
                            (float)profile.liveFadeEndBlocks(), 0, 0);
                } else glUniform4f(ringworld$coverage, 0, 0, 0, 0);
                ringworld$distance = distance;
            }
        }
        float y = g == null ? 0 : (float) RingMinecraftClientAccess.camera(mc).position().y;
        float ref = g == null ? 0 : (float) g.surfaceReferenceY();
        int chunks =
                g != null && RingDistortionTuning.enabled() ? RingDistortionTuning.chunks() : 0;
        int worldTop = g == null ? 0 : mc.level.getMaxY() + 1;
        if (circ == ringworld$circumference
                && chunks == ringworld$chunks
                && ref == ringworld$referenceY
                && y == ringworld$cameraY
                && worldTop == ringworld$worldTop) return;
        glUniform4f(ringworld$layout, g == null ? 0 : 1, circ, ref, y);
        if (chunks > 0) {
            var projection =
                    dev.ringworld.world.RingNearbyProjection.create(g, y, worldTop, chunks);
            glUniform4f(
                    ringworld$distortion,
                    1,
                    (float) projection.coreBlocks(),
                    (float) projection.blendEnd(),
                    (float) projection.referenceRadius());
        } else glUniform4f(ringworld$distortion, 0, 0, 0, 0);
        ringworld$circumference = circ;
        ringworld$chunks = chunks;
        ringworld$referenceY = ref;
        ringworld$cameraY = y;
        ringworld$worldTop = worldTop;
    }
}

// Iris 1.12 stores these in the per-frame uniform buffer instead of a bound GL program.
@Mixin(value = CommonUniforms.class, remap = false)
abstract class IrisPhaseUniforms {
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
            if (geometry == null || !RingShaderSupport.enabled() || !IrisPhaseTarget.hasLitTarget()
                    || RingMinecraftClientAccess.camera(client).getFluidInCamera() != FogType.NONE
                    || !RingSurfaceTextureRenderer.completeSurfaceReady()) return new Vector4f();
            var profile = RingClientLodTuning.profile(geometry, client.options.getEffectiveRenderDistance() * 16.0F);
            return new Vector4f((float)profile.liveFadeStartBlocks(), (float)profile.liveFadeEndBlocks(), 0, 0);
        });
    }
}

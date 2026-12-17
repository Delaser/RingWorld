package dev.ringworld.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.render.RingSectionShader;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Narrow compositor adapter for Minecraft 1.21.1's opaque chunk layers.
 *
 * <p>The legacy solid and cutout render types disable blending, so shader
 * alpha alone cannot continuously hand their visible surface to the Atlas.
 * Keep depth testing and writes unchanged and enable ordinary source-alpha
 * composition only while those RingWorld section buffers draw.</p>
 */
@Mixin(LevelRenderer.class)
abstract class LegacyTerrainHandoffBlendMixin {
    @WrapOperation(method = "renderSectionLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderInstance;apply()V"))
    private void ringworld$applySectionShader(ShaderInstance shader, Operation<Void> original) {
        RingSectionShader state = (RingSectionShader) shader;
        boolean previous = state.ringworld$setApplyingSection(true);
        try {
            original.call(shader);
        } finally {
            state.ringworld$setApplyingSection(previous);
        }
    }

    @Unique
    private boolean ringworld$terrainHandoffBlendActive;

    @Inject(
            method = "renderSectionLayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/RenderType;setupRenderState()V",
                    shift = At.Shift.AFTER))
    private void ringworld$beginTerrainHandoffBlend(
            RenderType renderType, double cameraX, double cameraY, double cameraZ,
            Matrix4f modelView, Matrix4f projection, CallbackInfo ci) {
        ringworld$terrainHandoffBlendActive = false;
        if (ClientRingState.geometry() == null
                || !ringworld$usesLegacyHandoffBlend(renderType)) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        ringworld$terrainHandoffBlendActive = true;
    }

    // A renderer may append local meshes with the still-bound section program.
    // End the intrinsic terrain projection at the final chunk-offset reset,
    // before callbacks at clear(). Each layer republishes it at apply().
    @Inject(method = "renderSectionLayer", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/shaders/Uniform;set(FFF)V",
            ordinal = 1, shift = At.Shift.AFTER))
    private void ringworld$endSectionProjection(CallbackInfo ci,
            @com.llamalad7.mixinextras.sugar.Local ShaderInstance shader) {
        if (ClientRingState.terrainGeometry() == null) return;
        var layout = shader.getUniform("RingWorldLayout");
        if (layout != null) {
            layout.set(0, 0, 0, 0);
            layout.upload();
        }
    }

    // Restore before ShaderInstance.clear(). NeoForge dispatches its
    // after-layer render-stage callback later in this method but before
    // RenderType.clearRenderState(), and that callback must not inherit blend.
    @Inject(
            method = "renderSectionLayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/ShaderInstance;clear()V",
                    shift = At.Shift.BEFORE))
    private void ringworld$endTerrainHandoffBlend(
            RenderType renderType, double cameraX, double cameraY, double cameraZ,
            Matrix4f modelView, Matrix4f projection, CallbackInfo ci) {
        if (!ringworld$terrainHandoffBlendActive) return;
        ringworld$terrainHandoffBlendActive = false;
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
    }

    @Unique
    private static boolean ringworld$usesLegacyHandoffBlend(RenderType renderType) {
        return renderType == RenderType.solid()
                || renderType == RenderType.cutoutMipped()
                || renderType == RenderType.cutout();
    }
}

package dev.ringworld.client.mixin;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingAtmosphereTuning;
import dev.ringworld.client.render.RingSurfaceTextureRenderer;
import dev.ringworld.client.render.RingCloudShaderState;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingSkyCycle;
import dev.ringworld.world.RingSkyProfile;
import dev.ringworld.world.RingSurfaceWeather;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fixed toned centre-star plus the texture-backed complete-ring surface for 1.20.1. */
@Mixin(LevelRenderer.class)
abstract class SkyRenderingMixin {
    @Shadow @Final private static ResourceLocation SUN_LOCATION;
    @Shadow private VertexBuffer starBuffer;
    @Shadow private int ticks;

    @Inject(method = "close", at = @At("TAIL"))
    private void ringworld$closeSkyGeometry(CallbackInfo ci) {
        RingSurfaceTextureRenderer.clear();
    }

    @Inject(
            method = "renderSky(Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FLnet/minecraft/client/Camera;ZLjava/lang/Runnable;)V",
            at = @At("HEAD"), cancellable = true)
    private void ringworld$renderProfileSky(
            PoseStack poseStack, Matrix4f projectionMatrix, float tickProgress,
            Camera camera, boolean renderBlocked, Runnable setupSkyFog, CallbackInfo ci) {
        RingGeometry geometry = ClientRingState.geometry();
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        if (camera != client.gameRenderer.getMainCamera() || dev.ringworld.client.RingShaderSupport.shadowView()
                || geometry == null || level == null
                || level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL) return;

        setupSkyFog.run();
        if (!renderBlocked && !skyBlockedByCamera(camera)) {
            RingSkyProfile profile = ClientRingState.skyProfile();
            RenderSystem.depthMask(false);
            // FogRenderer clears to the live backdrop at every height. Flat
            // sky discs would reintroduce a horizontal boundary.
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                    GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE,
                    GlStateManager.DestFactor.ZERO);
            float weatherAlpha = 1.0F - level.getRainLevel(tickProgress);
            float starBrightness = RingSkyCycle.starBrightness(
                    profile, level.getStarBrightness(tickProgress));
            float fade = RingAtmosphereTuning.exposure(level, camera);
            starBrightness += (Math.max(0.88F, starBrightness) - starBrightness) * fade;
            starBrightness *= weatherAlpha;
            if (starBrightness > 0.0F) {
                poseStack.pushPose();
                poseStack.mulPose(Axis.YP.rotationDegrees(-90.0F));
                poseStack.mulPose(Axis.XP.rotation(
                        RingSkyCycle.starFieldAngleRadians(
                                geometry, camera.getPosition().x)));
                RenderSystem.setShaderColor(
                        starBrightness, starBrightness, starBrightness, starBrightness);
                FogRenderer.setupNoFog();
                starBuffer.bind();
                starBuffer.drawWithShader(
                        poseStack.last().pose(), projectionMatrix,
                        GameRenderer.getPositionShader());
                VertexBuffer.unbind();
                poseStack.popPose();
                setupSkyFog.run();
            }

            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
        }
        // The continuous cleared backdrop and physical star field replace flat discs.
        // It intentionally omits vanilla sunrise, sun, moon, and black lower disc.
        ci.cancel();
    }

    // Offset only the cloud draw. Its mesh and the inverse shader transform
    // then see the same fractional cell, including on an automatic return.
    @ModifyArg(method = "renderLevel", index = 3, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderClouds("
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lorg/joml/Matrix4f;FDDD)V"))
    private double ringworld$continuousCloudX(double x) {
        return dev.ringworld.client.chart.ChartClouds.cameraX(x);
    }

    @Inject(method = "renderClouds", at = @At("HEAD"))
    private void ringworld$updateCloudTransform(PoseStack poseStack,
                                                Matrix4f projectionMatrix,
                                                float tickProgress,
                                                double cameraX,
                                                double cameraY,
                                                double cameraZ,
                                                CallbackInfo ci) {
        RingCloudShaderState.update(ticks + tickProgress, cameraX, cameraY, cameraZ);
    }

    @Redirect(method = "renderClouds", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShader(Ljava/util/function/Supplier;)V"))
    private void ringworld$selectCloudShader(java.util.function.Supplier<ShaderInstance> vanilla) {
        RenderSystem.setShader(ClientRingState.geometry() == null ? vanilla : RingCloudShaderState::shader);
    }

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void ringworld$beginRingSurfaceFrame(
            PoseStack poseStack, float tickProgress, long finishTime, boolean renderBlockOutline, Camera camera,
            GameRenderer gameRenderer, LightTexture lightTexture,
            Matrix4f projectionMatrix, CallbackInfo ci) {
        if (camera == Minecraft.getInstance().gameRenderer.getMainCamera()
                && !dev.ringworld.client.RingShaderSupport.shadowView() && ClientRingState.geometry() != null) {
            RingSurfaceTextureRenderer.beginLegacyProxyFrame();
        }
    }

    @Redirect(
            method = "renderClouds",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/DimensionSpecialEffects;getCloudHeight()F"))
    private float ringworld$attachCloudsToRim(DimensionSpecialEffects effects) {
        return ClientRingState.geometry() == null
                ? effects.getCloudHeight() : RingCloudShaderState.cloudBaseY();
    }

    @Inject(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;compileChunks(Lnet/minecraft/client/Camera;)V",
                    shift = At.Shift.AFTER))
    private void ringworld$renderRingAndSunAfterSectionSetup(
            PoseStack poseStack, float tickProgress, long finishTime, boolean renderBlockOutline, Camera camera,
            GameRenderer gameRenderer, LightTexture lightTexture,
            Matrix4f projectionMatrix, CallbackInfo ci) {
        RingGeometry geometry = ClientRingState.geometry();
        Minecraft client = Minecraft.getInstance();
        ClientLevel level = client.level;
        Vec3 cameraPosition = camera.getPosition();
        boolean renderBlocked = level != null
                && (level.effects().isFoggyAt(
                        Mth.floor(cameraPosition.x), Mth.floor(cameraPosition.y))
                    || client.gui.getBossOverlay().shouldCreateWorldFog());
        if (camera != client.gameRenderer.getMainCamera() || dev.ringworld.client.RingShaderSupport.shadowView()
                || geometry == null || level == null || renderBlocked
                || level.effects().skyType() != DimensionSpecialEffects.SkyType.NORMAL
                || skyBlockedByCamera(camera)) return;

        float weatherAlpha = 1.0F - level.getRainLevel(tickProgress);
        // Terrain remains visible through rain haze. The renderer publishes
        // this same reveal to the Atlas and live-terrain handoff shaders.
        float ringRain = RingSurfaceWeather.rain(level.getRainLevel(tickProgress));
        PoseStack view = new PoseStack();
        view.mulPoseMatrix(new Matrix4f(poseStack.last().pose()));
        Runnable draw = () -> {
            RingSurfaceTextureRenderer.render(view, geometry, cameraPosition, ringRain);
            ringworld$drawCenterStar(view, geometry, cameraPosition, level, tickProgress, weatherAlpha);
        };
        if (!dev.ringworld.client.RingShaderSupport.defer(draw)) draw.run();
    }

    private static void ringworld$drawCenterStar(PoseStack poseStack, RingGeometry geometry,
            Vec3 cameraPosition, ClientLevel level, float tickProgress, float weatherAlpha) {
        RingSkyProfile profile = ClientRingState.skyProfile();
        if (profile.lightSource() == RingSkyProfile.LightSource.NONE) return;
        RingSkyCycle.SunVisual visual = RingSkyCycle.sunVisual(
                level.getDayTime() + tickProgress);
        weatherAlpha *= 1.0F - dev.ringworld.client.RingDistortionTuning.axisBlend(geometry, cameraPosition);
        if (weatherAlpha <= 0.0F) return;
        Vec3 starDirection = dev.ringworld.client.RingDistortionTuning.centerDirection(geometry, cameraPosition);
        float starTiltRadians = (float)Math.atan2(starDirection.z, starDirection.y);

        poseStack.pushPose();
        poseStack.mulPose(Axis.XP.rotation(
                RingSkyCycle.FIXED_SUN_ANGLE_RADIANS + starTiltRadians));
        poseStack.mulPose(Axis.YP.rotationDegrees(-90.0F));
        Matrix4f pose = poseStack.last().pose();
        float halfWidth = profile.lightSource().halfWidth();

        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO);
        RenderSystem.setShader(RingSurfaceTextureRenderer::starShader);
        RenderSystem.setShaderTexture(0, SUN_LOCATION);
        RenderSystem.setShaderColor(visual.red(), visual.green(), visual.blue(),
                weatherAlpha * visual.brightness()
                        * RingSkyCycle.sunAlphaScale(profile));
        BufferBuilder vertices = Tesselator.getInstance().getBuilder();
        vertices.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        vertices.vertex(pose, -halfWidth, 100.0F, -halfWidth).uv(0.0F, 0.0F).endVertex();
        vertices.vertex(pose, halfWidth, 100.0F, -halfWidth).uv(1.0F, 0.0F).endVertex();
        vertices.vertex(pose, halfWidth, 100.0F, halfWidth).uv(1.0F, 1.0F).endVertex();
        vertices.vertex(pose, -halfWidth, 100.0F, halfWidth).uv(0.0F, 1.0F).endVertex();
        BufferUploader.drawWithShader(vertices.end());
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(true);
        poseStack.popPose();
    }

    private static boolean skyBlockedByCamera(Camera camera) {
        FogType fog = camera.getFluidInCamera();
        if (fog == FogType.POWDER_SNOW || fog == FogType.LAVA) return true;
        return camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS)
                    || living.hasEffect(MobEffects.DARKNESS));
    }
}

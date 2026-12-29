package dev.ringworld.client.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingAtmosphereTuning;
import dev.ringworld.world.RingSkyCycle;
import dev.ringworld.world.RingSkyProfile;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Matches ordinary-air RingWorld fog colour to the installed sky profile. */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    @Shadow private static float fogRed;
    @Shadow private static float fogGreen;
    @Shadow private static float fogBlue;

    @Inject(
            method = "setupColor(Lnet/minecraft/client/Camera;FLnet/minecraft/client/multiplayer/ClientLevel;IF)V",
            at = @At("TAIL"))
    private static void ringworld$matchSkyFog(
            Camera camera, float tickProgress, ClientLevel level,
            int renderDistanceChunks, float darkenWorldAmount, CallbackInfo ci) {
        if (ClientRingState.geometry() == null || level.dimension() != Level.OVERWORLD
                || camera.getFluidInCamera() != FogType.NONE
                || RingAtmosphereTuning.hasSpecialFog(camera, level)) return;

        RingSkyProfile profile = ClientRingState.skyProfile();
        float blend = 1.0F; // A cylinder has no altitude-dependent horizontal horizon.
        Vec3 sky = level.getSkyColor(camera.getPosition(), tickProgress);
        RingSkyCycle.FogColor matched = RingSkyCycle.fogColor(
                profile,
                new RingSkyCycle.FogColor(fogRed, fogGreen, fogBlue),
                new RingSkyCycle.FogColor((float)sky.x, (float)sky.y, (float)sky.z),
                blend);
        float fade = RingAtmosphereTuning.exposure(level, camera);
        fogRed = RingAtmosphereTuning.red(matched.red(), fade);
        fogGreen = RingAtmosphereTuning.green(matched.green(), fade);
        fogBlue = RingAtmosphereTuning.blue(matched.blue(), fade);
        RenderSystem.clearColor(fogRed, fogGreen, fogBlue, 0.0F);
    }
}

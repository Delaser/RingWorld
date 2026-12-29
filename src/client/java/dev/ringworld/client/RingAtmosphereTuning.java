package dev.ringworld.client;

import dev.ringworld.world.RingAtmosphere;
import dev.ringworld.world.RingSkyProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/** Session-local opt-in shared by sky extraction and the fog clear colour. */
public final class RingAtmosphereTuning {
    private static volatile boolean enabled;
    private RingAtmosphereTuning() { }
    public static boolean enabled() { return enabled; }
    public static void select(boolean value) { enabled = value; }

    public static float exposure(ClientLevel world, Camera camera) {
        if (!enabled || camera != Minecraft.getInstance().gameRenderer.getMainCamera()
                || RingShaderSupport.shadowView() || world.dimension() != Level.OVERWORLD
                || ClientRingState.skyProfile().backdrop() != RingSkyProfile.Backdrop.ATMOSPHERE
                || camera.getFluidInCamera() != FogType.NONE || hasSpecialFog(camera, world)) return 0;
        RingGeometry ring = ClientRingState.geometry();
        if (ring == null) return 0;
        int height = ClientRingState.wallHeightBlocks();
        return RingAtmosphere.exposure(ring, world.getMinBuildHeight() + height,
                height > 0 ? ClientRingState.wallStyle().thicknessBlocks() : 0,
                camera.getPosition().y, camera.getPosition().z, camera.getLookVector().z());
    }

    // Use the Night backdrop as the far end of the fade on all loaders.
    public static float red(float original, float amount) { return original + (5f / 255 - original) * amount; }
    public static float green(float original, float amount) { return original + (8f / 255 - original) * amount; }
    public static float blue(float original, float amount) { return original + (16f / 255 - original) * amount; }

    public static boolean hasSpecialFog(Camera camera, ClientLevel level) {
        Vec3 position = camera.getPosition();
        if (level.effects().isFoggyAt(Mth.floor(position.x), Mth.floor(position.y))
                || Minecraft.getInstance().gui.getBossOverlay().shouldCreateWorldFog()) {
            return true;
        }
        return camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS)
                    || living.hasEffect(MobEffects.DARKNESS));
    }
}

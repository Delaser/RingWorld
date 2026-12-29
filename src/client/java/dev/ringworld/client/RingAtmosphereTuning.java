package dev.ringworld.client;

import dev.ringworld.world.RingAtmosphere;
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

    /** Caller checks for the Atmosphere backdrop and a dry camera on its Minecraft version. */
    public static float exposure(ClientLevel world, Camera camera) {
        if (!enabled) return 0;
        RingGeometry ring = ClientRingState.geometry(world);
        if (ring == null || camera.entity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) return 0;
        int height = ClientRingState.wallHeightBlocks();
        return RingAtmosphere.exposure(ring, world.getMinY() + height,
                height > 0 ? ClientRingState.wallStyle().thicknessBlocks() : 0,
                camera.position().y, camera.position().z, camera.forwardVector().z());
    }

    // Use the Night backdrop as the far end of the fade on all loaders.
    public static float red(float original, float amount) { return original + (5f / 255 - original) * amount; }
    public static float green(float original, float amount) { return original + (8f / 255 - original) * amount; }
    public static float blue(float original, float amount) { return original + (16f / 255 - original) * amount; }
    public static int tint(int rgb, float amount) {
        if (amount <= 0) return rgb;
        int r = Math.round(red((rgb >> 16 & 255) / 255f, amount) * 255);
        int g = Math.round(green((rgb >> 8 & 255) / 255f, amount) * 255);
        int b = Math.round(blue((rgb & 255) / 255f, amount) * 255);
        return rgb & 0xFF000000 | r << 16 | g << 8 | b;
    }
}

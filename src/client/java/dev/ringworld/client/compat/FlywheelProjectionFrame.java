package dev.ringworld.client.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingNearbyProjection;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.LevelAccessor;
import org.lwjgl.opengl.GL20;

/** Render-thread state published once for the Flywheel engine that owns the current frame. */
public final class FlywheelProjectionFrame {
    private static long revision;
    private static RingGeometry geometry;
    private static RingNearbyProjection correction;

    private FlywheelProjectionFrame() { }

    public static void begin(LevelAccessor owner) {
        Minecraft client = Minecraft.getInstance();
        geometry = owner == client.level ? ClientRingState.geometry(client.level) : null;
        correction = geometry == null ? null
                : RingDistortionTuning.projection(geometry, client.gameRenderer.getMainCamera().getPosition());
        revision++;
    }

    public static long revision() { return revision; }

    public static void upload(int layout, int vertical, int distortion) {
        if (geometry == null) {
            GL20.glUniform4i(layout, 0, 0, 0, 0);
            return;
        }
        GL20.glUniform4i(layout, 1, geometry.circumferenceBlocks(), geometry.widthBlocks(), 0);
        GL20.glUniform4f(vertical, (float)geometry.surfaceReferenceY(), 0, 0, 0);
        GL20.glUniform4f(distortion, RingDistortionTuning.enabled() ? 1f : 0f,
                (float)correction.coreBlocks(), (float)correction.blendEnd(), (float)correction.referenceRadius());
    }
}

package dev.ringworld.client.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingNearbyProjection;
import net.minecraft.client.Minecraft;
import dev.engine_room.flywheel.api.backend.RenderContext;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL20;

/** Render-thread state published once for the Flywheel engine that owns the current frame. */
public final class FlywheelProjectionFrame {
    private static long revision;
    private static RingGeometry geometry;
    private static RingNearbyProjection correction;
    private static volatile boolean entityShaders;
    private static Vec3 eye;
    private static float partialTick;

    private FlywheelProjectionFrame() { }

    public static void begin(RenderContext context) {
        Minecraft client = Minecraft.getInstance();
        geometry = context.level() == client.level && context.renderer() == client.levelRenderer
                && context.camera() == client.gameRenderer.getMainCamera() ? ClientRingState.terrainGeometry() : null;
        eye = geometry == null ? Vec3.ZERO : context.camera().getPosition();
        partialTick = context.partialTick();
        correction = geometry == null ? null : RingDistortionTuning.projection(geometry, eye);
        revision++;
    }

    public static void entityShaders(boolean enabled) { entityShaders = enabled; }

    /** The entity dispatcher draws at its interpolated position, before model-local transforms. */
    public static Vec3 pivot(Entity entity) {
        if (entity == null || !entityShaders || geometry == null || entity.level() != Minecraft.getInstance().level) return null;
        double x = Mth.lerp((double)partialTick, entity.xOld, entity.getX()) - eye.x;
        double y = Mth.lerp((double)partialTick, entity.yOld, entity.getY()) - eye.y;
        double z = Mth.lerp((double)partialTick, entity.zOld, entity.getZ()) - eye.z;
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) ? new Vec3(x, y, z) : null;
    }

    public static long revision() { return revision; }

    public static void upload(int layout, int vertical, int distortion) {
        if (geometry == null) {
            GL20.glUniform4i(layout, 0, 0, 0, 0);
            return;
        }
        GL20.glUniform4i(layout, geometry.toroidal() ? 2 : 1, geometry.circumferenceBlocks(), geometry.widthBlocks(), 0);
        GL20.glUniform4f(vertical, (float)geometry.surfaceReferenceY(), 0, 0, 0);
        GL20.glUniform4f(distortion, RingDistortionTuning.enabled() ? 1f : 0f,
                (float)correction.coreBlocks(), (float)correction.blendEnd(), (float)correction.referenceRadius());
    }
}

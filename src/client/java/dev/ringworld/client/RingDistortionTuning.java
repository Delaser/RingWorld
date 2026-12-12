package dev.ringworld.client;

import dev.ringworld.world.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Session-local nearby block correction; default on, with no resource reload. */
public final class RingDistortionTuning {
    private static boolean enabled = true;
    private static int chunks = 3;
    private RingDistortionTuning() { }
    public static boolean enabled() { return enabled; }
    public static int chunks() { return chunks; }
    public static String select(boolean value) { enabled = value; return summary(); }
    public static String distance(int value) {
        if (value < 1 || value > 8) throw new IllegalArgumentException("distance must be 1–8 chunks");
        chunks = value; return summary();
    }
    public static void clearSession() { enabled = true; chunks = 3; }
    public static String summary() {
        return "Nearby block correction: " + (enabled ? "on" : "off")
                + "; correction " + chunks + " chunks in each direction (this client only)";
    }
    public interface AxisView {
        boolean ringworld$canCross();
        float ringworld$roll(float partial);
    }

    public static float axisBlend(RingGeometry geometry, Vec3 eye) {
        var client = Minecraft.getInstance();
        if (!(client.player instanceof AxisView flight) || !flight.ringworld$canCross()) return 0;
        double centre = geometry.physicalCenterY();
        double clearance = centre - client.level.getMaxY();
        if (clearance <= 32) return 0;
        double span = Math.min(128.0, clearance - 24);
        double t = Math.clamp((eye.y - (centre - 24 - span)) / span, 0.0, 1.0);
        return (float)(t * t * (3 - 2 * t));
    }

    public static RingNearbyProjection projection(RingGeometry geometry, Vec3 camera) {
        Minecraft client = Minecraft.getInstance();
        double top = client.level == null ? 320.0 : client.level.getMinY() + client.level.getHeight();
        var local = RingNearbyProjection.create(geometry, camera.y, top, chunks);
        float blend = axisBlend(geometry, camera);
        if (blend == 0) return local;
        // At the axis every longitude must describe the same physical cylinder.
        // Keep a positive core for the projection's slope calculations.
        return new RingNearbyProjection(geometry,
                local.referenceRadius() + blend * (geometry.radius() - local.referenceRadius()),
                camera.y, Math.max(0.001, local.coreBlocks() * (1.0 - blend)));
    }
    public static Vec3 centerDirection(RingGeometry geometry, Vec3 camera) {
        return enabled ? new Vec3(0, projection(geometry, camera).cameraRadius(), -camera.z).normalize()
                : geometry.directionToRingCenter(camera);
    }
    public static RingObjectTransform object(RingGeometry geometry, Vec3 camera, double x, double y, double z) {
        return enabled ? projection(geometry, camera).object(camera, x, y, z)
                : RingObjectTransform.fromCameraRelative(geometry, camera, x, y, z);
    }
    public static AABB bounds(RingGeometry geometry, AABB box, Vec3 camera) {
        return enabled ? projection(geometry, camera).bounds(box, camera)
                : geometry.toCameraLocalBounds(box, camera);
    }
}

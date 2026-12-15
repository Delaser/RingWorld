package dev.ringworld.client;

import dev.ringworld.world.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Session-local nearby block correction; default on, with no resource reload. */
public final class RingDistortionTuning {
    private static boolean enabled = true;
    private static int chunks = 3;
    private static RingGeometry previousGeometry;
    private static boolean previousEnabled;
    private static int previousChunks;
    private RingDistortionTuning() { }
    public static boolean enabled() { return enabled; }
    public static int chunks() { return chunks; }
    public static String select(boolean value) { enabled = value; return summary(); }
    public static String distance(int value) {
        if (value < 1 || value > 8) throw new IllegalArgumentException("distance must be 1–8 chunks");
        chunks = value; return summary();
    }
    public static void clearSession() { enabled = true; chunks = 3; previousGeometry = null; previousEnabled = false; previousChunks = 0; }
    public static boolean sessionCleared() { return enabled && chunks == 3 && previousGeometry == null && !previousEnabled && previousChunks == 0; }
    /** Main-thread graph invalidation also covers a stationary observer. No chunk recompilation. */
    public static void tick(Minecraft client) {
        RingGeometry geometry = ClientRingState.geometry();
        if (geometry == null) { previousGeometry = null; return; }
        if (!geometry.equals(previousGeometry) || enabled != previousEnabled || chunks != previousChunks) {
            if (client.levelRenderer != null) client.levelRenderer.needsUpdate();
            previousGeometry = geometry;
            previousEnabled = enabled;
            previousChunks = chunks;
        }
    }
    public static String summary() {
        return "Nearby block correction: " + (enabled ? "on" : "off")
                + "; correction " + chunks + " chunks in each direction (this client only)";
    }
    public interface AxisView {
        boolean ringworld$canCross();
        float ringworld$roll(float partial);
    }

    public static float axisBlend(RingGeometry geometry, Vec3 eye) {
        if (geometry == null || geometry.toroidal() || eye.y < geometry.physicalCenterY() - 152) return 0;
        var client = Minecraft.getInstance();
        if (client == null || !(client.player instanceof AxisView flight) || !flight.ringworld$canCross()) return 0;
        double clearance = geometry.physicalCenterY() - (client.level.getMaxBuildHeight() - 1);
        if (clearance <= 32) return 0;
        double span = Math.min(128.0, clearance - 24);
        return (float)RingAxisFlight.smooth((eye.y - (geometry.physicalCenterY() - 24 - span)) / span);
    }

    public static RingNearbyProjection projection(RingGeometry geometry, Vec3 camera) {
        Minecraft client = Minecraft.getInstance();
        double top = client == null || client.level == null ? 320.0 : client.level.getMinBuildHeight() + client.level.getHeight();
        var local = RingNearbyProjection.create(geometry, camera.y, top, chunks);
        float blend = axisBlend(geometry, camera);
        if (blend == 0) return local;
        return new RingNearbyProjection(geometry,
                local.referenceRadius() + blend * (geometry.radius() - local.referenceRadius()),
                camera.y, Math.max(0.001, local.coreBlocks() * (1.0 - blend)));
    }
    public static Vec3 centerDirection(RingGeometry geometry, Vec3 camera) {
        return enabled ? new Vec3(0, projection(geometry, camera).cameraRadius(), -camera.z).normalize()
                : geometry.directionToRingCenter(camera);
    }
    public static RingObjectTransform object(RingGeometry geometry, Vec3 camera, double x, double y, double z) {
        if (geometry.toroidal()) {
            double minor = geometry.widthBlocks() / (2 * Math.PI);
            double c = Math.cos(geometry.wrapZ(camera.z) / minor);
            double k = c / Math.max(geometry.radius() + minor * c, 96);
            return new RingObjectTransform(new Vec3(x, y + lift(k, x) + lift(1 / minor, z), z),
                    Math.atan(k * Math.copySign(Math.max(0, Math.abs(x) - 6), x)), 1.0);
        }
        return enabled ? projection(geometry, camera).object(camera, x, y, z)
                : RingObjectTransform.fromCameraRelative(geometry, camera, x, y, z);
    }
    private static double lift(double k, double x) {
        double d = Math.max(0, Math.abs(x) - 6);
        return k * d * d / (Math.sqrt(1 + k * k * d * d) + 1);
    }
    public static float widthRotation(RingGeometry ring, double z) {
        double d = Math.copySign(Math.max(0, Math.abs(z) - 6), z);
        return (float)-Math.atan(2 * Math.PI * d / ring.widthBlocks());
    }
    public static AABB bounds(RingGeometry geometry, AABB box, Vec3 camera) {
        if (geometry.toroidal()) {
            double minor = geometry.widthBlocks() / (2 * Math.PI);
            double c = Math.cos(geometry.wrapZ(camera.z) / minor);
            double k = c / Math.max(geometry.radius() + minor * c, 96);
            double dx = Math.max(Math.abs(box.minX - camera.x), Math.abs(box.maxX - camera.x));
            double dz = Math.max(Math.abs(box.minZ - camera.z), Math.abs(box.maxZ - camera.z));
            double xLift = lift(k, dx), zLift = lift(1 / minor, dz);
            return new AABB(box.minX - camera.x, box.minY - camera.y + Math.min(0, xLift), box.minZ - camera.z,
                    box.maxX - camera.x, box.maxY - camera.y + Math.max(0, xLift) + zLift, box.maxZ - camera.z);
        }
        return enabled ? projection(geometry, camera).bounds(box, camera)
                : geometry.toCameraLocalBounds(box, camera);
    }
}

package dev.ringworld.client.render;

import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingNearbyProjection;
import java.util.Objects;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Immutable view shared by renderers and their asynchronous visibility workers. */
public record RingRenderView(RingGeometry geometry, Vec3 camera,
                             RingNearbyProjection nearbyCorrection) {
    public RingRenderView {
        Objects.requireNonNull(geometry);
        Objects.requireNonNull(camera);
    }

    /** Capture on the client thread; subsequent queries never read live client state. */
    public static RingRenderView capture(RingGeometry geometry, Vec3 camera) {
        return new RingRenderView(geometry, camera, !geometry.toroidal() && RingDistortionTuning.enabled()
                ? RingDistortionTuning.projection(geometry, camera) : null);
    }

    public Vec3 position(Vec3 canonical) {
        if (geometry.toroidal()) return RingDistortionTuning.object(geometry, camera, canonical.x - camera.x,
                canonical.y - camera.y, canonical.z - camera.z).cameraLocalPosition();
        return nearbyCorrection == null ? geometry.toCameraLocal(canonical, camera)
                : nearbyCorrection.position(canonical, camera);
    }

    /** Project a camera-relative culling volume with the same view as its section meshes. */
    public AABB relativeBounds(double x, double y, double z, double half) {
        double cx = camera.x + x;
        double cy = camera.y + y;
        double cz = camera.z + z;
        return bounds(new AABB(cx - half, cy - half, cz - half, cx + half, cy + half, cz + half));
    }

    public AABB bounds(AABB canonical) {
        if (geometry.toroidal()) return RingDistortionTuning.bounds(geometry, canonical, camera);
        return nearbyCorrection == null ? geometry.toCameraLocalBounds(canonical, camera)
                : nearbyCorrection.bounds(canonical, camera);
    }
}

package dev.ringworld.world;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Shared rigid pose for objects whose vertices are submitted outside the
 * curved chunk-terrain shader.
 *
 * <p>The anchor is embedded exactly on the cylinder, then its ordinary model
 * vertices are rotated into the anchor's local tangent frame. Interaction
 * overlays also use the tangent scale so their width follows the curved terrain
 * at the anchor height, without changing gameplay coordinates.</p>
 */
public record RingObjectTransform(Vec3 cameraLocalPosition, double tangentAngleRadians,
                                  double tangentScale) {
    /** Express this independently moving pose in a rigid parent's tangent frame.
     * Both poses must use the same camera. Neither pose applies terrain stretch. */
    public RingObjectTransform rigidRelativeTo(RingObjectTransform parent) {
        Vec3 delta = cameraLocalPosition.subtract(parent.cameraLocalPosition);
        double angle = (float) parent.tangentAngleRadians;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        return new RingObjectTransform(new Vec3(cos * delta.x + sin * delta.y,
                cos * delta.y - sin * delta.x, delta.z), tangentAngleRadians - angle, 1.0);
    }

    /** Camera-local endpoint fixed to an owner, even when the two positions use different X images. */
    public Vec3 rigidAttachment(RingGeometry geometry, Vec3 owner, Vec3 attachment) {
        double x = geometry.shortestCircumferenceDelta(owner.x, attachment.x);
        double y = attachment.y - owner.y;
        double angle = (float)tangentAngleRadians;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        return cameraLocalPosition.add(cos * x - sin * y, sin * x + cos * y, attachment.z - owner.z);
    }

    /** Enclose an entity-local box after the dispatcher translates and rotates its rigid model. */
    public AABB rigidBounds(AABB localBox) {
        double angle = (float)tangentAngleRadians;
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);
        Vec3 center = localBox.getCenter();
        double x = cameraLocalPosition.x + cos * center.x - sin * center.y;
        double y = cameraLocalPosition.y + sin * center.x + cos * center.y;
        double z = cameraLocalPosition.z + center.z;
        double halfX = localBox.getXsize() * 0.5;
        double halfY = localBox.getYsize() * 0.5;
        double halfZ = localBox.getZsize() * 0.5;
        double extentX = Math.abs(cos) * halfX + Math.abs(sin) * halfY;
        double extentY = Math.abs(sin) * halfX + Math.abs(cos) * halfY;
        return new AABB(x - extentX, y - extentY, z - halfZ, x + extentX, y + extentY, z + halfZ);
    }

    public static RingObjectTransform fromCameraRelative(
            RingGeometry geometry, Vec3 cameraIntrinsicPosition,
            double relativeX, double relativeY, double relativeZ) {
        Vec3 anchor = cameraIntrinsicPosition.add(relativeX, relativeY, relativeZ);
        return new RingObjectTransform(
                geometry.toCameraLocal(anchor, cameraIntrinsicPosition),
                geometry.tangentFrameAngle(cameraIntrinsicPosition.x, anchor.x),
                geometry.physicalRadiusAt(anchor.y) / geometry.radius());
    }
}

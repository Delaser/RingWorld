package dev.ringworld.platform.neoforge.compat.create610;

import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingObjectTransform;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Exact-tuple per-instance TrackVisual curvature composition. */
public final class RingCreate610TrackInstanceTransform {
    private RingCreate610TrackInstanceTransform() { }

    /**
     * Applies {@code T(curved) R(tangent) T(-flat) native} without discarding
     * any native scale, rotation, or model-local translation.
     */
    public static boolean setCurved(
            Matrix4f output, Matrix4fc nativePose, Vec3i renderOrigin,
            Vec3 camera, RingGeometry geometry) {
        if (output == null || nativePose == null || renderOrigin == null
                || camera == null || geometry == null
                || !finite(camera.x) || !finite(camera.y) || !finite(camera.z)
                || !finite(nativePose)) {
            return false;
        }

        double flatX = nativePose.m30();
        double flatY = nativePose.m31();
        double flatZ = nativePose.m32();
        double anchorX = (double) renderOrigin.getX() + flatX;
        double anchorY = (double) renderOrigin.getY() + flatY;
        double anchorZ = (double) renderOrigin.getZ() + flatZ;
        if (!finite(anchorX) || !finite(anchorY) || !finite(anchorZ)) return false;

        // The instance origin and the camera can be on different presentation charts.
        // Project the nearest image, then undo the original local translation below.
        double dx = geometry.shortestCircumferenceDelta(camera.x, anchorX);
        double dz = geometry.deltaZ(camera.z, anchorZ);
        RingObjectTransform transform = RingDistortionTuning.object(
                geometry, camera, dx, anchorY - camera.y, dz);
        Vec3 curvedCameraLocal = transform.cameraLocalPosition();
        double curvedX = curvedCameraLocal.x + camera.x - renderOrigin.getX();
        double curvedY = curvedCameraLocal.y + camera.y - renderOrigin.getY();
        double curvedZ = curvedCameraLocal.z + camera.z - renderOrigin.getZ();
        double angle = transform.tangentAngleRadians();
        if (!finite(curvedX) || !finite(curvedY) || !finite(curvedZ) || !finite(angle)) {
            return false;
        }

        output.identity()
                .translate((float) curvedX, (float) curvedY, (float) curvedZ)
                .rotateZ((float) angle);
        if (geometry.toroidal()) output.rotateX(RingDistortionTuning.widthRotation(geometry, dz));
        output.translate((float) -flatX, (float) -flatY, (float) -flatZ)
                .mul(nativePose);
        return finite(output);
    }

    private static boolean finite(double value) {
        return Double.isFinite(value);
    }

    private static boolean finite(Matrix4fc matrix) {
        return Float.isFinite(matrix.m00()) && Float.isFinite(matrix.m01())
                && Float.isFinite(matrix.m02()) && Float.isFinite(matrix.m03())
                && Float.isFinite(matrix.m10()) && Float.isFinite(matrix.m11())
                && Float.isFinite(matrix.m12()) && Float.isFinite(matrix.m13())
                && Float.isFinite(matrix.m20()) && Float.isFinite(matrix.m21())
                && Float.isFinite(matrix.m22()) && Float.isFinite(matrix.m23())
                && Float.isFinite(matrix.m30()) && Float.isFinite(matrix.m31())
                && Float.isFinite(matrix.m32()) && Float.isFinite(matrix.m33());
    }
}

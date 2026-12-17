package dev.ringworld.platform.neoforge.compat.create610;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingObjectTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Create-free matrix composition used by the exact Flywheel adapter. */
public final class RingCreate610FlywheelTransform {
    private RingCreate610FlywheelTransform() { }

    public static void applyCurvedEmbedding(
            PoseStack matrices, Vec3 renderOriginRelativeAnchor,
            Vec3 cameraPosition, Vec3i renderOrigin, RingGeometry geometry) {
        Vec3 anchor = renderOriginRelativeAnchor.add(
                renderOrigin.getX(), renderOrigin.getY(), renderOrigin.getZ());
        RingObjectTransform transform = RingDistortionTuning.object(
                geometry, cameraPosition, anchor.x - cameraPosition.x,
                anchor.y - cameraPosition.y, anchor.z - cameraPosition.z);
        Vec3 renderLocal = transform.cameraLocalPosition().add(
                cameraPosition.x - renderOrigin.getX(),
                cameraPosition.y - renderOrigin.getY(),
                cameraPosition.z - renderOrigin.getZ());
        matrices.translate(renderLocal.x, renderLocal.y, renderLocal.z);
        matrices.mulPose(Axis.ZP.rotation((float) transform.tangentAngleRadians()));
    }

    /** Reconstructs the world pose from Flywheel's exact float visual-position interpolation. */
    public static Vec3 recoverVisualWorldPosition(
            double oldX, double oldY, double oldZ,
            double x, double y, double z,
            float partialTick, Vec3i renderOrigin) {
        if (renderOrigin == null) return null;
        float visualX = (float) (Mth.lerp((double) partialTick, oldX, x)
                - renderOrigin.getX());
        float visualY = (float) (Mth.lerp((double) partialTick, oldY, y)
                - renderOrigin.getY());
        float visualZ = (float) (Mth.lerp((double) partialTick, oldZ, z)
                - renderOrigin.getZ());
        Vec3 recovered = new Vec3(
                visualX + renderOrigin.getX(),
                visualY + renderOrigin.getY(),
                visualZ + renderOrigin.getZ());
        return finite(recovered.x) && finite(recovered.y) && finite(recovered.z)
                ? recovered : null;
    }

    /**
     * Sets the child-environment delta that moves a native Flywheel block-origin
     * transform from flat render-origin-local space into RingWorld's tangent frame.
     */
    public static boolean setCurvedBlockEmbedding(
            Matrix4f pose, Matrix3f normal, BlockPos anchor,
            Vec3 cameraPosition, Vec3i renderOrigin, RingGeometry geometry) {
        if (anchor == null) {
            identity(pose, normal);
            return false;
        }
        return setCurvedPointEmbedding(pose, normal, Vec3.atLowerCornerOf(anchor),
                cameraPosition, renderOrigin, geometry);
    }

    /** Curves a native world-space Flywheel pose around its exact floating-point anchor. */
    public static boolean setCurvedPointEmbedding(
            Matrix4f pose, Matrix3f normal, Vec3 anchor,
            Vec3 cameraPosition, Vec3i renderOrigin, RingGeometry geometry) {
        if (pose == null || normal == null || anchor == null || cameraPosition == null
                || renderOrigin == null || geometry == null
                || !finite(anchor.x) || !finite(anchor.y) || !finite(anchor.z)
                || !finite(cameraPosition.x) || !finite(cameraPosition.y)
                || !finite(cameraPosition.z)) {
            identity(pose, normal);
            return false;
        }

        double flatX = anchor.x - renderOrigin.getX();
        double flatY = anchor.y - renderOrigin.getY();
        double flatZ = anchor.z - renderOrigin.getZ();
        RingObjectTransform transform = RingDistortionTuning.object(
                geometry, cameraPosition,
                anchor.x - cameraPosition.x,
                anchor.y - cameraPosition.y,
                anchor.z - cameraPosition.z);
        Vec3 curved = transform.cameraLocalPosition().add(
                cameraPosition.x - renderOrigin.getX(),
                cameraPosition.y - renderOrigin.getY(),
                cameraPosition.z - renderOrigin.getZ());
        double angle = transform.tangentAngleRadians();
        if (!finite(flatX) || !finite(flatY) || !finite(flatZ)
                || !finite(curved.x) || !finite(curved.y) || !finite(curved.z)
                || !finite(angle)) {
            identity(pose, normal);
            return false;
        }

        pose.identity()
                .translate((float) curved.x, (float) curved.y, (float) curved.z)
                .rotateZ((float) angle)
                .translate((float) -flatX, (float) -flatY, (float) -flatZ);
        normal.identity().rotateZ((float) angle);
        if (!pose.isFinite() || !normal.isFinite()) {
            identity(pose, normal);
            return false;
        }
        return true;
    }

    private static void identity(Matrix4f pose, Matrix3f normal) {
        if (pose != null) pose.identity();
        if (normal != null) normal.identity();
    }

    private static boolean finite(double value) {
        return Double.isFinite(value);
    }

}

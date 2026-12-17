package dev.ringworld.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingObjectTransform;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class RingObjectPose {
    private RingObjectPose() { }

    public static void translate(
            PoseStack poseStack, double x, double y, double z, boolean matchTerrainScale) {
        RingGeometry geometry = ClientRingState.geometry();
        if (geometry == null) {
            poseStack.translate(x, y, z);
            return;
        }
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        RingObjectTransform transform = RingDistortionTuning.object(
                geometry, camera, x, y, z);
        Vec3 local = transform.cameraLocalPosition();
        poseStack.translate(local.x, local.y, local.z);
        poseStack.mulPose(Axis.ZP.rotation((float)transform.tangentAngleRadians()));
        if (matchTerrainScale) poseStack.scale((float) transform.tangentScale(), 1.0f, 1.0f);
    }
}

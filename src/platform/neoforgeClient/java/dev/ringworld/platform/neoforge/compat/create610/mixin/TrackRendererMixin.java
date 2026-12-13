package dev.ringworld.platform.neoforge.compat.create610.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.trains.track.TrackBlockEntity;
import com.simibubi.create.content.trains.track.TrackRenderer;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.platform.neoforge.compat.create610.RingCreate610TrackRenderDiagnostics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Feeds exact Create backend-OFF track meshes to the native terrain shader intrinsically. */
@Mixin(value = TrackRenderer.class, remap = false)
abstract class TrackRendererMixin {
    private static final String RENDER_SAFE =
            "renderSafe(Lcom/simibubi/create/content/trains/track/TrackBlockEntity;F"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V";

    @ModifyVariable(
            method = RENDER_SAFE,
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0,
            require = 1,
            expect = 1,
            allow = 1)
    private PoseStack ringworld$useIntrinsicCameraRelativePose(
            PoseStack incoming,
            @Local(argsOnly = true) TrackBlockEntity owner) {
        Minecraft client = Minecraft.getInstance();
        Level level = ((BlockEntity) owner).getLevel();
        if (level == null || level != client.level || !level.isClientSide
                || !dev.ringworld.server.RingNether.periodic(level.dimension())
                || ClientRingState.terrainGeometry() == null
                || VisualizationManager.supportsVisualization(level)) {
            return incoming;
        }

        Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
        var ownerPos = ((BlockEntity) owner).getBlockPos();
        PoseStack intrinsic = new PoseStack();
        intrinsic.translate(
                ownerPos.getX() - camera.x,
                ownerPos.getY() - camera.y,
                ownerPos.getZ() - camera.z);
        RingCreate610TrackRenderDiagnostics.recordIntrinsicPose(
                ownerPos, incoming, intrinsic, camera);
        return intrinsic;
    }
}

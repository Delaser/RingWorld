package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.render.CurvedRingFrustum;
import dev.ringworld.world.RingGeometry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Makes terrain visibility use the same cylindrical space as its shader. */
@Mixin(LevelRenderer.class)
abstract class ChunkRenderingDataPreparerMixin {
    /**
     * Vanilla's smart section occlusion propagates visibility through a flat
     * six-face graph. A mountain can therefore stop traversal to sections
     * which the cylindrical transform later bends back into view. Use
     * vanilla's supported non-occluding traversal for the RingWorld only;
     * render distance and the curved frustum still reject irrelevant
     * sections.
     */
    @Redirect(method = "setupRender", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/Minecraft;smartCull:Z"))
    private boolean ringworld$useFlatSectionOcclusion(Minecraft client) {
        return ClientRingState.terrainGeometry() == null && client.smartCull;
    }

    // ViewArea follows the player but the traversal invalidation follows the eye.
    // Rebuild recycled slots even if a detached observer has remained stationary.
    @Inject(method = "setupRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ViewArea;repositionCamera(DD)V",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void ringworld$refreshDetachedView(Camera camera, Frustum frustum,
                                                boolean captured, boolean spectator, CallbackInfo ci) {
        if (ClientRingState.terrainGeometry() != null && camera.getEntity() != Minecraft.getInstance().player) {
            ((LevelRenderer)(Object)this).needsUpdate();
        }
    }

    @ModifyVariable(method = "applyFrustum", at = @At("HEAD"), argsOnly = true)
    private Frustum ringworld$curveCollectedChunkFrustum(Frustum frustum) {
        return ringworld$wrap(frustum);
    }

    private static Frustum ringworld$wrap(Frustum frustum) {
        RingGeometry geometry = ClientRingState.terrainGeometry();
        Minecraft client = Minecraft.getInstance();
        if (geometry == null || client.gameRenderer == null
                || !client.gameRenderer.getMainCamera().isInitialized()) return frustum;
        Vec3 cameraPosition = client.gameRenderer.getMainCamera().getPosition();
        return new CurvedRingFrustum(frustum, geometry, cameraPosition);
    }
}

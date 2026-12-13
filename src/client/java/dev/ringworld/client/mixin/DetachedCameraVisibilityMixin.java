package dev.ringworld.client.mixin;

import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import net.minecraft.client.renderer.culling.Frustum;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep the vanilla section graph current when the camera moves independently of the player. */
@Mixin(LevelRenderer.class)
abstract class DetachedCameraVisibilityMixin {
    @Shadow @Final private SectionOcclusionGraph sectionOcclusionGraph;

    // 1.21.1 recycles ViewArea slots around the player, but invalidates the graph
    // on camera movement. A stationary observer can otherwise retain the old
    // slots indefinitely and never queue the newly visible sections for meshing.
    @Inject(method = "setupRender", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ViewArea;repositionCamera(DD)V",
            shift = At.Shift.AFTER), require = 1, allow = 1)
    private void ringworld$refreshDetachedView(Camera camera, Frustum frustum,
                                                boolean captured, boolean spectator, CallbackInfo ci) {
        if (ClientRingState.terrainGeometry() != null && camera.getEntity() != Minecraft.getInstance().player) {
            sectionOcclusionGraph.invalidate();
        }
    }
}

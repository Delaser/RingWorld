package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumOcclusionMixin {
    // Use the renderer's blocking capture queue for the opt-in circuit only.
    @ModifyVariable(method = "updateChunks(Z)V", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
    private boolean ringworld$buildBeforeCapture(boolean immediate) {
        return immediate || (dev.ringworld.world.RingFilmWindow.active() && ClientRingState.geometry() != null);
    }

    @Inject(method = "shouldUseOcclusionCulling", at = @At("HEAD"), cancellable = true)
    private void ringworld$curvedVisibility(CallbackInfoReturnable<Boolean> cir) {
        if (ClientRingState.terrainGeometry() != null) cir.setReturnValue(false);
    }
}

package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumChartTracker;
import dev.ringworld.client.compat.SodiumMeshBridge;
import java.lang.invoke.MethodHandles;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Use Sodium's own immediate terrain pass for the first frame in the new image. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
abstract class SodiumChartFrameMixin {
    @Shadow private ClientLevel world;
    @Unique private boolean ringworld$shifted;

    @ModifyVariable(method = "setupTerrain",
            at = @At("HEAD"), ordinal = 1, argsOnly = true, require = 1, allow = 1)
    private boolean ringworld$drawShiftedTerrain(boolean immediate) {
        // Consume even when the caller already requested immediate rendering.
        ringworld$shifted = SodiumChartTracker.takeRefresh(world);
        SodiumMeshBridge.arm(ringworld$shifted ? world : null, immediate);
        return ringworld$shifted || immediate;
    }

    @Inject(method = {"reload", "setWorld"}, at = @At("HEAD"), require = 0)
    private void ringworld$resetBridge(CallbackInfo ci) {
        SodiumMeshBridge.reset();
    }

    @ModifyVariable(method = "setupTerrain", ordinal = 1, argsOnly = true, require = 0, allow = 1,
            at = @At(value = "INVOKE",
                    target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager;runAsyncTasks()V"))
    private boolean ringworld$afterTransfer(boolean immediate) {
        if (!SodiumMeshBridge.consumeInstalled()) return immediate;
        ringworld$shifted = false;
        return false;
    }

    // Embeddium drains its tasks before updating chunks. The rebuild lists at
    // this point still describe the previous chart. Seed the new lists before
    // the immediate build, then let its regular cull see the uploaded meshes.
    @Inject(method = "setupTerrain", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lme/jellysquid/mods/sodium/client/render/chunk/RenderSectionManager;runAsyncTasks()V"),
            require = 0, allow = 1)
    private void ringworld$prepareShiftedLists(Camera camera, @Coerce Object viewport, int frame,
                                              boolean spectator, boolean immediate, CallbackInfo ci) {
        if (!ringworld$shifted) return;
        ringworld$shifted = false;
        SodiumChartTracker.prepareLists(MethodHandles.lookup(), this, camera, viewport, frame, spectator);
    }
}

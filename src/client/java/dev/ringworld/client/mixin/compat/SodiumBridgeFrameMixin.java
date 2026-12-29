package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumMeshBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
abstract class SodiumBridgeFrameMixin {
    @Inject(method = {"reload", "loadLevel", "deleteRendererState", "unloadLevel"}, at = @At("HEAD"))
    private void ringworld$resetBridge(CallbackInfo ci) {
        SodiumMeshBridge.reset();
    }

    // Only retire the extra immediate request after tracker events and the
    // render-distance reload check. Never downgrade a caller's own request.
    @ModifyVariable(method = "setupTerrain", ordinal = 1, argsOnly = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/util/profiling/Profiler;get()Lnet/minecraft/util/profiling/ProfilerFiller;"))
    private boolean ringworld$skipFullRebuild(boolean immediate) {
        return !SodiumMeshBridge.consumeInstalled() && immediate;
    }
}

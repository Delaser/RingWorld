package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumMeshBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTracker", remap = false)
abstract class SodiumBridgeTrackerMixin implements SodiumMeshBridge.Ready {
    @Inject(method = "forEachEvent", at = @At("HEAD"))
    private void ringworld$openBatch(CallbackInfo ci) {
        SodiumMeshBridge.open(this);
    }

    @Inject(method = "forEachEvent", at = @At("RETURN"))
    private void ringworld$closeBatch(CallbackInfo ci) {
        SodiumMeshBridge.close();
    }
}

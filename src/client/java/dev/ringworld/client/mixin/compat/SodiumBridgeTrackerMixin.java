package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.client.compat.SodiumMeshBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import it.unimi.dsi.fastutil.longs.LongCollection;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTracker", remap = false)
abstract class SodiumBridgeTrackerMixin implements SodiumMeshBridge.Ready {
    @Unique private LongCollection ringworld$unloads;
    @Unique private Object ringworld$unloadHandler;

    // The tracker drains and clears removals first. Save their arguments for
    // this batch so only actual, matched adds can borrow old mesh storage.
    @WrapOperation(method = "forEachEvent", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/map/ChunkTracker;forEachChunk("
                    + "Lit/unimi/dsi/fastutil/longs/LongCollection;"
                    + "Lnet/caffeinemc/mods/sodium/client/render/chunk/map/ChunkTracker$ChunkEventHandler;)V"))
    private void ringworld$dispatch(LongCollection keys, @Coerce Object handler, Operation<Void> submit) {
        if (!SodiumMeshBridge.armed(this)) {
            submit.call(keys, handler);
        } else if (ringworld$unloads == null) {
            ringworld$unloads = new LongArrayList(keys);
            ringworld$unloadHandler = handler;
        } else {
            var removed = ringworld$unloads;
            var unload = ringworld$unloadHandler;
            ringworld$unloads = null;
            ringworld$unloadHandler = null;
            SodiumMeshBridge.dispatch(keys, () -> {
                submit.call(removed, unload);
                submit.call(keys, handler);
            });
        }
    }
}

package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.ringworld.client.compat.SodiumMeshBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager", remap = false)
abstract class SodiumBridgeRegionKeysMixin {
    @Unique private final SodiumMeshBridge.Keys ringworld$keys = new SodiumMeshBridge.Keys();

    @ModifyExpressionValue(method = {"create", "getForChunk"}, at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;key(III)J"))
    private long ringworld$regionSlot(long key) {
        return ringworld$keys.key(key);
    }
}

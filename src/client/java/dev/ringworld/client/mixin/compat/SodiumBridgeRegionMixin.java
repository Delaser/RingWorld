package dev.ringworld.client.mixin.compat;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ringworld.client.compat.SodiumAirGraph;
import dev.ringworld.client.compat.SodiumMeshBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion", remap = false)
abstract class SodiumBridgeRegionMixin implements SodiumAirGraph.Anchor {
    @Unique private boolean ringworld$hasOrigin;
    @Unique private int ringworld$x;
    @Unique private int ringworld$z;
    @Unique private SodiumMeshBridge.Slot ringworld$keepSlot;

    @Inject(method = "addSection", at = @At("HEAD"))
    private void ringworld$anchor(@Coerce Object value, CallbackInfo ci) {
        var section = (SodiumMeshBridge.Section) value;
        if (value instanceof SodiumAirGraph.Node node) node.ringworld$admit(this);
        ringworld$anchorAt(section.getChunkX(), section.getChunkZ());
    }

    @Override public void ringworld$anchorAt(int x, int z) {
        ringworld$x = x >> 3;
        ringworld$z = z >> 3;
        ringworld$hasOrigin = true;
    }

    @ModifyReturnValue(method = "getX", at = @At("RETURN"))
    private int ringworld$x(int x) { return ringworld$hasOrigin ? ringworld$x : x; }
    @ModifyReturnValue(method = "getZ", at = @At("RETURN"))
    private int ringworld$z(int z) { return ringworld$hasOrigin ? ringworld$z : z; }
    @ModifyReturnValue(method = "getChunkX", at = @At("RETURN"))
    private int ringworld$chunkX(int x) { return ringworld$hasOrigin ? ringworld$x << 3 : x; }
    @ModifyReturnValue(method = "getChunkZ", at = @At("RETURN"))
    private int ringworld$chunkZ(int z) { return ringworld$hasOrigin ? ringworld$z << 3 : z; }

    @Inject(method = "removeSection", at = @At("HEAD"))
    private void ringworld$pair(@Coerce Object value, CallbackInfo ci) {
        ringworld$keepSlot = SodiumMeshBridge.retain((SodiumMeshBridge.Section) value);
    }

    @WrapOperation(method = "removeSection", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/data/SectionRenderDataStorage;removeData(I)V"))
    private void ringworld$freeSlot(@Coerce Object storage, int index, Operation<Void> remove) {
        if (ringworld$keepSlot == null) remove.call(storage, index);
        else ringworld$keepSlot.defer(() -> remove.call(storage, index));
    }

    @Inject(method = "removeSection", at = @At("RETURN"))
    private void ringworld$endRemove(CallbackInfo ci) {
        ringworld$keepSlot = null;
    }
}

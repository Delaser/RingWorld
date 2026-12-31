package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumAirGraph;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSection", remap = false)
abstract class SodiumAirSectionMixin implements SodiumAirGraph.Node {
    @Shadow @Final @Mutable private int chunkX;
    @Shadow @Final @Mutable private int chunkZ;

    // Set only at initial region admission. Any queue entry or worker
    // permanently hands this node back to the renderer's normal lifecycle.
    @Unique private SodiumAirGraph.Anchor ringworld$unused;

    @Override public void ringworld$admit(SodiumAirGraph.Anchor region) { ringworld$unused = region; }
    @Override public SodiumAirGraph.Anchor ringworld$unusedRegion() { return ringworld$unused; }

    @Inject(method = {"setPendingUpdate", "setRunningJob"}, at = @At("HEAD"), require = 2, allow = 2)
    private void ringworld$hasWork(CallbackInfo ci) {
        ringworld$unused = null;
    }

    @Override public void ringworld$translateAir(int x, int z) {
        chunkX = x;
        chunkZ = z;
    }
}

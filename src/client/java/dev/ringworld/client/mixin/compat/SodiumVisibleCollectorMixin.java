package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.compat.SodiumListCoverage;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.lists.SortedRenderLists;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.lists.VisibleChunkCollector", remap = false)
abstract class SodiumVisibleCollectorMixin {
    @Unique private SodiumListCoverage ringworld$coverage;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ringworld$start(CallbackInfo ci) {
        if (ClientRingState.geometry() != null) ringworld$coverage = new SodiumListCoverage();
    }

    @Inject(method = "visit", at = @At("HEAD"))
    private void ringworld$visit(RenderSection section, boolean visible, CallbackInfo ci) {
        if (ringworld$coverage != null) {
            ringworld$coverage.visit(visible, section.getChunkX(), section.getChunkY(),
                    section.getChunkZ(), section.isBuilt());
        }
    }

    @Inject(method = "createRenderLists", at = @At("RETURN"))
    private void ringworld$attach(CallbackInfoReturnable<SortedRenderLists> cir) {
        ((SodiumListCoverage.Owner) cir.getReturnValue()).ringworld$setCoverage(ringworld$coverage);
    }
}

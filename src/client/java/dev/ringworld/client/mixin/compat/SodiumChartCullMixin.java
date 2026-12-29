package dev.ringworld.client.mixin.compat;

import dev.ringworld.client.compat.SodiumChartTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Make the new view's tasks available to Sodium's immediate mesh submission. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
abstract class SodiumChartCullMixin {
    @Shadow @Final private ClientLevel level;
    @Shadow private void consumeCullTaskResults(boolean wait) { throw new AssertionError(); }

    // A cull may still read old region coordinates. Join it before removing
    // sections from the old chart, then let the tracker apply paired events.
    @Inject(method = "beforeSectionUpdates", at = @At("HEAD"), require = 0)
    private void ringworld$finishOldRead(CallbackInfo ci) {
        if (SodiumChartTracker.awaitingCull(level)) consumeCullTaskResults(true);
    }

    // A previous camera's task can otherwise keep the new one from being scheduled.
    @Inject(method = "prepareRenderTrees", at = @At("HEAD"), require = 0)
    private void ringworld$finishOldView(CallbackInfo ci) {
        if (SodiumChartTracker.awaitingCull(level)) consumeCullTaskResults(true);
    }

    // Waiting for mesh jobs alone is ineffective until the culler submits its task list.
    @Inject(method = "prepareRenderTrees", at = @At("RETURN"), require = 0)
    private void ringworld$prepareNewView(CallbackInfo ci) {
        if (SodiumChartTracker.takeCull(level)) consumeCullTaskResults(true);
    }
}

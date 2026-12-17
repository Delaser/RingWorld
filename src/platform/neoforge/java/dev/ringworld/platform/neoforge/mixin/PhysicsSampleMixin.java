package dev.ringworld.platform.neoforge.mixin;

import dev.ringworld.platform.neoforge.PhysicsPlotAdapter;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import dev.ringworld.client.ClientRingState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sampled simulation poses feed both the client's collision data and its renderer. */
@Pseudo
@Mixin(targets = "dev.ryanhcode.sable.network.client.SubLevelSnapshotInterpolator", remap = false)
abstract class PhysicsSampleMixin {
    // Put the incoming packet in this client's chart before interpolation,
    // otherwise two consecutive samples can sweep the diameter in one tick.
    @Inject(method = "receiveSnapshot(ILdev/ryanhcode/sable/companion/math/Pose3dc;)V",
            at = @At("HEAD"), require = 0)
    private void ringworld$placePacket(int tick, @Coerce Object pose, CallbackInfo ci) {
        ringworld$placeSample(tick, pose, ci);
    }

    @Inject(method = "getSampleAt(DLdev/ryanhcode/sable/companion/math/Pose3d;)V",
            at = @At("RETURN"), require = 0)
    private void ringworld$placeSample(double tick, @Coerce Object pose, CallbackInfo ci) {
        if (!PhysicsPlotAdapter.active()) return;
        var client = Minecraft.getInstance();
        if (client.level == null || client.level.dimension() != Level.OVERWORLD || client.player == null) return;
        var ring = ClientRingState.geometry();
        if (ring != null) PhysicsPlotAdapter.placeSample(pose, ring, client.player.getX());
    }
}

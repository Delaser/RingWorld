package dev.ringworld.client.mixin;

import dev.ringworld.RingWorldMod;
import dev.ringworld.client.ClientRingState;
import dev.ringworld.client.RingDistortionTuning;
import dev.ringworld.world.RingAxisFlight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
abstract class AxisFlightPlayerMixin implements RingDistortionTuning.AxisView {
    @Shadow private int positionReminder;
    @Shadow private double xLast;
    @Shadow private double yLast1;
    @Shadow private float yRotLast;
    @Shadow private float xRotLast;
    @Unique private boolean ringworld$carryJump;
    @Unique private float ringworld$roll;
    @Unique private float ringworld$fromRoll;
    @Unique private float ringworld$previousRoll;
    @Unique private int ringworld$elapsed;

    @Override public boolean ringworld$canCross() {
        var client = Minecraft.getInstance();
        return client.level != null && client.level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                && client.getSingleplayerServer() != null && client.getCameraEntity() == (Object)this
                && ClientRingState.geometry() != null && RingAxisFlight.eligible((LocalPlayer)(Object)this);
    }

    @Override public float ringworld$roll(float partial) {
        return ringworld$previousRoll + (ringworld$roll - ringworld$previousRoll) * partial;
    }

    @Inject(method = "aiStep", at = @At("HEAD"))
    private void ringworld$updateFlight(CallbackInfo ci) {
        if (!ringworld$carryJump && ringworld$roll == 0 && ringworld$previousRoll == 0) return;
        if (!ringworld$canCross()) {
            ringworld$carryJump = false;
            ringworld$roll = ringworld$previousRoll = 0;
            return;
        }
        LocalPlayer player = (LocalPlayer)(Object)this;
        if (!Minecraft.getInstance().options.keyJump.isDown()) ringworld$carryJump = false;
        ringworld$previousRoll = ringworld$roll;
        // Hold the arriving view steady. Only settle upright after release, or
        // well into the descent when approaching real terrain with jump held.
        boolean clearOfAxis = !player.isFallFlying()
                || ClientRingState.geometry().physicalCenterY() - player.getEyeY() >= 24;
        if (ringworld$roll != 0 && (ringworld$elapsed > 0
                || (clearOfAxis && !ringworld$carryJump) || player.getEyeY() < player.level().getMaxBuildHeight() - 1)) {
            ringworld$elapsed++;
            ringworld$roll = (float)(ringworld$fromRoll *
                    (1.0 - RingAxisFlight.smooth((ringworld$elapsed - 8) / 40.0)));
        }
    }

    @ModifyArg(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"), index = 1)
    private double ringworld$carryAscent(double impulse) {
        return ringworld$carryJump && impulse > 0 ? -impulse : impulse;
    }

    // A very slow ascent can cross within vanilla's movement epsilon. Ensure
    // this particular step is transmitted before changing coordinate frames.
    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void ringworld$sendAxisStep(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer)(Object)this;
        if (p.getY() > p.yo && Math.abs(p.getY() - yLast1) <= 2.0E-4 && ringworld$canCross()
                && RingAxisFlight.crossing(ClientRingState.geometry(), p.level().getMaxBuildHeight() - 1,
                        p.yo + p.getEyeHeight(), p.getEyeY())) {
            positionReminder = 19;
        }
    }

    // Send the ordinary, short final movement first. The integrated server folds
    // that accepted step independently. The following packet is destination-local.
    @Inject(method = "sendPosition", at = @At("TAIL"))
    private void ringworld$crossAxis(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer)(Object)this;
        if (yLast1 != p.getY() || p.getY() <= p.yo || !ringworld$canCross()) return;
        var ring = ClientRingState.geometry();
        if (!RingAxisFlight.crossing(ring, p.level().getMaxBuildHeight() - 1, p.yo + p.getEyeHeight(), p.getEyeY())) return;
        // At a pole yaw is free. Absorb the half turn there, so holding
        // straight up requires no roll or subsequent camera correction.
        float offset = RingAxisFlight.poleOffset(p.getXRot());
        RingAxisFlight.fold(p, ring, false, offset);
        xLast = p.getX();
        yLast1 = p.getY();
        yRotLast = p.getYRot();
        xRotLast = p.getXRot();
        p.yBob = p.yBobO = yRotLast;
        p.xBob = p.xBobO = xRotLast;
        if (offset == 0) ringworld$roll += ringworld$roll > 0 ? -(float)Math.PI : (float)Math.PI;
        ringworld$fromRoll = ringworld$previousRoll = ringworld$roll;
        ringworld$elapsed = 0;
        ringworld$carryJump = !p.isFallFlying() && p.input.jumping;
        RingWorldMod.LOGGER.info("[axis-flight] client crossed to {}, yaw={} pitch={} roll={} carry={}",
                p.position(), yRotLast, xRotLast, ringworld$roll, ringworld$carryJump);
    }
}

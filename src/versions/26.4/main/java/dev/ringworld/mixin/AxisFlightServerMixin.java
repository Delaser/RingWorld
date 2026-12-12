package dev.ringworld.mixin;

import dev.ringworld.RingWorldMod;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.world.RingAxisFlight;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fold only an accepted movement step of the local integrated owner, never a teleport. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class AxisFlightServerMixin {
    @Shadow public ServerPlayer player;
    @Shadow public abstract void resetPosition();
    @Unique private double ringworld$previousEye;

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;handlePlayerPositionChange(DDDFFZZ)V"))
    private void ringworld$beforeFlightStep(CallbackInfo ci) {
        ringworld$previousEye = player.getEyeY();
    }

    @Inject(method = "handleMovePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/network/ServerGamePacketListenerImpl;handlePlayerPositionChange(DDDFFZZ)V",
            shift = At.Shift.AFTER))
    private void ringworld$afterFlightStep(CallbackInfo ci) {
        var world = player.level();
        if (world.dimension() != Level.OVERWORLD || !world.getServer().isSingleplayer()
                || !world.getServer().isSingleplayerOwner(new net.minecraft.server.players.NameAndId(player.getGameProfile()))
                || player.getCamera() != player || !RingAxisFlight.eligible(player)) return;
        var ring = RingWorldServer.geometryFor(world);
        if (!RingAxisFlight.crossing(ring, world.getMaxY(), ringworld$previousEye, player.getEyeY())) return;
        RingAxisFlight.fold(player, ring, true, RingAxisFlight.poleOffset(player.getXRot()));
        resetPosition();
        world.getChunkSource().move(player);
        RingWorldMod.LOGGER.info("[axis-flight] server crossed to {}", player.position());
    }
}

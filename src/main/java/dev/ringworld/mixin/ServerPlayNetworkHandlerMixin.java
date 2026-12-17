package dev.ringworld.mixin;

import dev.ringworld.world.RingGeometry;
import dev.ringworld.world.RingPlayerMovementAccess;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import dev.ringworld.server.RingWorldServer;
import dev.ringworld.server.RingWorldMultiplayerTest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Accepts a client's continuous presentation coordinate while keeping the
 * authoritative server entity in the single canonical circumference plane.
 * The fold happens after vanilla validates the small local step and does not
 * send a corrective teleport back to the client.
 */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerPlayNetworkHandlerMixin implements RingPlayerMovementAccess {
    @Shadow public ServerPlayer player;
    @Shadow private double firstGoodX;
    @Shadow private double firstGoodZ;
    @Shadow private double lastGoodX;
    @Shadow private double lastGoodZ;
    @Shadow private double vehicleFirstGoodX;
    @Shadow private double vehicleFirstGoodZ;
    @Shadow private double vehicleLastGoodX;
    @Shadow private double vehicleLastGoodZ;

    @Override
    public void ringworld$resetPlayerMovementBaselines() {
        firstGoodX = player.getX();
        lastGoodX = player.getX();
        firstGoodZ = lastGoodZ = player.getZ();
    }

    // Work on the main thread after the thread handoff and original validation.
    // Moving frames decode their local coordinates at the handoff. Wrapping a
    // raw local X alone there would make Z and X refer to different spaces.
    @ModifyVariable(method = "handleMovePlayer", argsOnly = true, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;serverLevel()Lnet/minecraft/server/level/ServerLevel;",
            ordinal = 1))
    private ServerboundMovePlayerPacket ringworld$projectPlayerMovement(ServerboundMovePlayerPacket packet) {
        ServerLevel world = player.serverLevel();
        if (!packet.hasPosition() || !RingWorldServer.periodic(world)) return packet;
        RingGeometry geometry = RingWorldServer.geometryFor(world);
        double presentationX = packet.getX(player.getX());
        double nearestX = geometry.nearestImageX(presentationX, player.getX());
        RingWorldMultiplayerTest.recordPlayerMovementPacket(player, nearestX, geometry);
        double canonicalTargetX = geometry.wrapX(nearestX);

        // Server-owned pose changes such as entering a bed can choose the
        // adjacent canonical image without passing through this packet path.
        // Bring vanilla's anti-cheat baselines back to the image nearest the
        // authoritative pose before it computes a flat-space displacement.
        double alignedFirstGoodX = geometry.nearestImageX(firstGoodX, player.getX());
        double baselineShift = alignedFirstGoodX - firstGoodX;
        if (baselineShift != 0.0) {
            firstGoodX += baselineShift;
            lastGoodX += baselineShift;
        }

        // Validate a seam crossing entirely within the destination chart.
        // Letting vanilla move the bounding box from C-epsilon to C makes its
        // collision reconciliation inspect a box spanning two periodic block
        // charts, which can reject the otherwise ordinary final step. Shift
        // the source pose and anti-cheat baselines first, then give vanilla a
        // local epsilon-sized move ending directly in canonical storage.
        if (canonicalTargetX != nearestX) {
            double localSourceX = geometry.nearestImageX(player.getX(), canonicalTargetX);
            double sourceShift = localSourceX - player.getX();
            if (sourceShift != 0.0) {
                player.setPos(localSourceX, player.getY(), player.getZ());
                firstGoodX += sourceShift;
                lastGoodX += sourceShift;
                RingWorldServer.recordPlayerCanonicalWrap(player);
            }
        }

        double presentationZ = packet.getZ(player.getZ());
        double targetZ = geometry.wrapZ(presentationZ);
        if (geometry.toroidal()) {
            double localSourceZ = geometry.nearestImageZ(player.getZ(), targetZ);
            firstGoodZ = geometry.nearestImageZ(firstGoodZ, localSourceZ);
            lastGoodZ = geometry.nearestImageZ(lastGoodZ, localSourceZ);
            if (localSourceZ != player.getZ()) player.setPos(player.getX(), player.getY(), localSourceZ);
        }
        if (canonicalTargetX == presentationX && targetZ == presentationZ) return packet;
        return new ServerboundMovePlayerPacket.PosRot(canonicalTargetX,
                packet.getY(player.getY()), targetZ,
                packet.getYRot(player.getYRot()), packet.getXRot(player.getXRot()),
                packet.isOnGround());
    }

    @Inject(method = "handleMovePlayer", at = @At("TAIL"))
    private void ringworld$foldPlayerAfterMovement(ServerboundMovePlayerPacket packet, CallbackInfo ci) {
        ServerLevel world = player.serverLevel();
        if (!RingWorldServer.periodic(world)) return;
        double beforeZ = player.getZ();
        double shift = RingWorldServer.canonicalizeEntityPosition(player, RingWorldServer.geometryFor(world));
        firstGoodZ += player.getZ() - beforeZ;
        lastGoodZ += player.getZ() - beforeZ;
        if (shift == 0.0) return;
        RingWorldServer.recordPlayerCanonicalWrap(player);
        // Vanilla's anti-cheat baselines must move to the same coordinate
        // chart or the next perfectly ordinary packet looks C blocks long.
        firstGoodX += shift;
        lastGoodX += shift;
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
            method = "handleMoveVehicle",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;getX()D"))
    private double ringworld$projectVehicleMovement(ServerboundMoveVehiclePacket packet) {
        ServerLevel world = player.serverLevel();
        Entity vehicle = player.getRootVehicle();
        if (!RingWorldServer.periodic(world) || vehicle == player) return packet.getX();
        RingGeometry geometry = RingWorldServer.geometryFor(world);
        return geometry.nearestImageX(packet.getX(), vehicle.getX());
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
            method = "handleMoveVehicle",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/game/ServerboundMoveVehiclePacket;getZ()D"))
    private double ringworld$projectVehicleMovementZ(ServerboundMoveVehiclePacket packet) {
        ServerLevel world = player.serverLevel();
        Entity vehicle = player.getRootVehicle();
        if (!RingWorldServer.periodic(world) || vehicle == player) return packet.getZ();
        RingGeometry geometry = RingWorldServer.geometryFor(world);
        return geometry.nearestImageZ(packet.getZ(), vehicle.getZ());
    }

    @Inject(method = "handleMoveVehicle", at = @At("TAIL"))
    private void ringworld$foldVehicleAfterMovement(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
        ServerLevel world = player.serverLevel();
        Entity vehicle = player.getRootVehicle();
        if (!RingWorldServer.periodic(world) || vehicle == player) return;
        RingGeometry geometry = RingWorldServer.geometryFor(world);
        double beforeVehicleZ = vehicle.getZ();
        double vehicleShift = RingWorldServer.canonicalizeEntityPosition(vehicle, geometry);
        vehicleFirstGoodZ += vehicle.getZ() - beforeVehicleZ;
        vehicleLastGoodZ += vehicle.getZ() - beforeVehicleZ;
        if (vehicleShift != 0.0) {
            vehicleFirstGoodX += vehicleShift;
            vehicleLastGoodX += vehicleShift;
        }
        // Passenger poses were calculated before the vehicle folded.
        vehicle.getSelfAndPassengers().skip(1).forEach(passenger -> {
            double beforeZ = passenger.getZ();
            double passengerShift = RingWorldServer.canonicalizeEntityPosition(passenger, geometry);
            if (passenger == player) {
                firstGoodZ += passenger.getZ() - beforeZ;
                lastGoodZ += passenger.getZ() - beforeZ;
            }
            if (passenger == player && passengerShift != 0.0) {
                firstGoodX += passengerShift;
                lastGoodX += passengerShift;
            }
        });
    }
}

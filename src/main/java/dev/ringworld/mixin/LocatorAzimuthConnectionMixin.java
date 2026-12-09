package dev.ringworld.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.ringworld.server.RingWorldServer;
import net.minecraft.server.level.ServerLevel;
import dev.ringworld.world.RingGeometry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Locator bar across the seam, server half (azimuth): shortest way round, not flat X. */
@Mixin(targets = "net.minecraft.world.waypoints.WaypointTransmitter$EntityAzimuthConnection")
abstract class LocatorAzimuthConnectionMixin {
    @Shadow @Final private ServerPlayer receiver;

    @WrapOperation(method = "update", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ringworld$ringAzimuthDelta(Vec3 receiverPos, Vec3 sourcePos, Operation<Vec3> original) {
        return ringworld$ringDelta(receiver.level(), receiverPos, sourcePos, original.call(receiverPos, sourcePos));
    }

    /**
     * The angle sent with the connect packet. Optional: without it the first packet points the
     * flat way and {@code update} corrects it a tick later, so a failed hook must not be fatal.
     */
    @WrapOperation(method = "<init>", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;subtract(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 ringworld$ringInitialAzimuthDelta(Vec3 receiverPos, Vec3 sourcePos, Operation<Vec3> original,
                                                   @Local(argsOnly = true) ServerPlayer newReceiver) {
        return ringworld$ringDelta(newReceiver.level(), receiverPos, sourcePos, original.call(receiverPos, sourcePos));
    }

    private static Vec3 ringworld$ringDelta(Level level, Vec3 receiverPos, Vec3 sourcePos, Vec3 flat) {
        if (!(level instanceof ServerLevel world) || world.dimension() != Level.OVERWORLD) return flat;
        RingGeometry geometry = RingWorldServer.geometryFor(world);
        return new Vec3(geometry.shortestCircumferenceDelta(sourcePos.x, receiverPos.x), flat.y, flat.z);
    }
}

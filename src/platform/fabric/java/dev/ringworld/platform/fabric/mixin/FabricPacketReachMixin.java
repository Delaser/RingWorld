package dev.ringworld.platform.fabric.mixin;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class FabricPacketReachMixin {
    @Shadow public ServerPlayer player;

    @ModifyArg(method = "handleUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"), index = 0)
    private Vec3 ringworld$nearestBlockCenter(Vec3 target) {
        return RingInteractionReach.nearestPosition(player, target);
    }

    @Redirect(method = "handleInteract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/AABB;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"))
    private double ringworld$nearestEntityDistance(AABB box, Vec3 eye) {
        return RingInteractionReach.nearestBox(player, box).distanceToSqr(eye);
    }
}

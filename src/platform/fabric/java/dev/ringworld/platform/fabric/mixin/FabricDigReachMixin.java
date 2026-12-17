package dev.ringworld.platform.fabric.mixin;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(ServerPlayerGameMode.class)
abstract class FabricDigReachMixin {
    @Shadow @Final protected ServerPlayer player;

    @ModifyArg(method = "handleBlockBreakAction", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(Lnet/minecraft/world/phys/Vec3;)D"), index = 0)
    private Vec3 ringworld$nearestBlockCenter(Vec3 target) {
        return RingInteractionReach.nearestPosition(player, target);
    }
}

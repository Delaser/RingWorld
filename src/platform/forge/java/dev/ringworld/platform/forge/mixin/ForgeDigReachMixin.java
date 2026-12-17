package dev.ringworld.platform.forge.mixin;

import dev.ringworld.server.RingInteractionReach;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Forge 47.4's raw reach lookup. NeoForge 47.1 only calls ordinary canReach. */
@Mixin(ServerPlayerGameMode.class)
abstract class ForgeDigReachMixin {
    @Shadow @Final protected ServerPlayer player;

    @ModifyArg(method = "handleBlockBreakAction", at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/server/level/ServerPlayer;canReachRaw(Lnet/minecraft/core/BlockPos;D)Z"),
            index = 0, require = 0)
    private BlockPos ringworld$rawReachTarget(BlockPos pos) {
        return RingInteractionReach.nearestBlock(player, pos);
    }
}
